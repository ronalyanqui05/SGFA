package pe.edu.sigfa.trayectoria.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.nota.domain.RegistroAcademico;
import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.repository.RegistroAcademicoRepository;
import pe.edu.sigfa.nota.repository.SituacionAcademicaRepository;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.repository.PlanCursoRepository;
import pe.edu.sigfa.reporte.service.ReglasAcademicas;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.repository.TrayectoriaRepository;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Convalidacion de cursos en un traslado interno (cambio de especialidad o de plan dentro del instituto): los cursos que
 * el estudiante ya aprobo en la trayectoria de origen y que tienen el mismo nombre en el plan de destino se registran
 * en la trayectoria nueva con la misma nota y el mismo periodo en que se cursaron, con situacion CONVALIDADO y la
 * Resolucion Directoral de convalidacion como observacion (p. ej. "RD N° 00123-2026"). Nunca se pisa una nota que la
 * trayectoria de destino ya tenga.
 */
@Service
public class ConvalidacionService {

    public static final String CODIGO_CONVALIDADO = "CONVALIDADO";

    private static final Pattern RD = Pattern.compile("(?i)^\\s*R\\.?\\s*D\\.?\\s*(?:N\\s*[°º.o]?)?\\s*(\\d{1,6})\\s*-\\s*(\\d{4})\\s*$");

    private final TrayectoriaRepository trayectoriaRepository;
    private final RegistroAcademicoRepository registroRepository;
    private final PlanCursoRepository planCursoRepository;
    private final SituacionAcademicaRepository situacionRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public ConvalidacionService(TrayectoriaRepository trayectoriaRepository, RegistroAcademicoRepository registroRepository,
                                 PlanCursoRepository planCursoRepository, SituacionAcademicaRepository situacionRepository,
                                 SesionActual sesionActual, AuditoriaService auditoriaService) {
        this.trayectoriaRepository = trayectoriaRepository;
        this.registroRepository = registroRepository;
        this.planCursoRepository = planCursoRepository;
        this.situacionRepository = situacionRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    /** Un curso del plan de destino que se puede convalidar con una nota ya aprobada en el origen. */
    public record Equivalencia(Long planCursoDestinoId, String cursoDestino, int cicloDestino, Long registroOrigenId,
                               String cursoOrigen, Double nota, String periodoOrigen) {
    }

    /** Las equivalencias por nombre de curso entre dos trayectorias del mismo estudiante. */
    @Transactional(readOnly = true)
    public List<Equivalencia> proponer(Long origenId, Long destinoId) {
        sesionActual.requerirAutenticacion();
        Trayectoria origen = obtener(origenId);
        Trayectoria destino = obtener(destinoId);
        validarPar(origen, destino);
        return calcular(origen, destino);
    }

    /**
     * Convalida los cursos elegidos (ids de curso del plan de destino). Las equivalencias se vuelven a calcular aqui, no se
     * confia en lo que mande la pantalla. Todo o nada.
     *
     * @return cuantos cursos se convalidaron.
     */
    @Transactional
    public int convalidar(Long origenId, Long destinoId, String resolucion, List<Long> planCursosDestinoIds) {
        sesionActual.requerirAutenticacion();
        Trayectoria origen = obtener(origenId);
        Trayectoria destino = obtener(destinoId);
        validarPar(origen, destino);
        String rd = normalizarRd(resolucion);
        if (planCursosDestinoIds == null || planCursosDestinoIds.isEmpty()) {
            throw new ValidacionException("Seleccione al menos un curso para convalidar.");
        }
        Set<Long> elegidos = new HashSet<>(planCursosDestinoIds);
        List<Equivalencia> validas = calcular(origen, destino).stream()
                .filter(e -> elegidos.contains(e.planCursoDestinoId())).toList();
        if (validas.isEmpty()) {
            throw new ValidacionException("Ninguno de los cursos elegidos se puede convalidar (ya tienen nota o no tienen equivalente aprobado).");
        }

        SituacionAcademica convalidado = situacionRepository.findByCodigo(CODIGO_CONVALIDADO)
                .orElseThrow(() -> new ValidacionException("Falta la situacion CONVALIDADO en el catalogo."));
        Map<Long, PlanCurso> cursosDestino = new HashMap<>();
        planCursoRepository.findConDetallePorPlan(destino.getPlanEstudio().getId()).forEach(pc -> cursosDestino.put(pc.getId(), pc));
        Map<Long, RegistroAcademico> origenPorId = new HashMap<>();
        registroRepository.findConDetalleDeTrayectoria(origen.getId()).forEach(r -> origenPorId.put(r.getId(), r));
        Usuario actor = sesionActual.obtenerUsuarioActual().orElse(null);

        List<RegistroAcademico> nuevos = new ArrayList<>();
        for (Equivalencia e : validas) {
            RegistroAcademico base = origenPorId.get(e.registroOrigenId());
            nuevos.add(new RegistroAcademico(destino, cursosDestino.get(e.planCursoDestinoId()), base.getPeriodo(),
                    base.getNotaFinal(), convalidado, rd, actor));
        }
        registroRepository.saveAll(nuevos);
        auditoriaService.registrar(actor, "CONVALIDAR_CURSOS", "trayectorias_academicas", destino.getId().toString(),
                nuevos.size() + " cursos desde la trayectoria " + origen.getId() + " con " + rd);
        return nuevos.size();
    }

    /** "RD N° 00123-2026" a partir de lo que se escriba ("rd 123-2026", "RD N°00123-2026"...); el numero se conserva tal cual. */
    public static String normalizarRd(String texto) {
        if (texto == null || texto.isBlank()) {
            throw new ValidacionException("Escriba la RD de convalidacion (por ejemplo: RD N° 00123-2026).");
        }
        Matcher m = RD.matcher(texto);
        if (!m.matches()) {
            throw new ValidacionException("La RD debe tener el formato RD N° 00123-2026 (numero y año).");
        }
        return "RD N° " + m.group(1) + "-" + m.group(2);
    }

    // ------------------------------------------------------------------ apoyo

    private List<Equivalencia> calcular(Trayectoria origen, Trayectoria destino) {
        // la nota vigente de cada curso del origen (la mas reciente), solo si esta aprobada
        Map<String, RegistroAcademico> aprobadasPorNombre = new HashMap<>();
        Set<Long> vistos = new HashSet<>();
        for (RegistroAcademico r : registroRepository.findConDetalleDeTrayectoria(origen.getId())) { // la mas reciente primero
            if (!vistos.add(r.getPlanCurso().getId())) {
                continue;
            }
            if (ReglasAcademicas.aprobada(r.getNotaFinal())) {
                aprobadasPorNombre.putIfAbsent(clave(r.getPlanCurso().getCurso().getNombre()), r);
            }
        }
        Set<Long> conNota = new HashSet<>();
        registroRepository.findConDetalleDeTrayectoria(destino.getId()).forEach(r -> conNota.add(r.getPlanCurso().getId()));

        List<Equivalencia> salida = new ArrayList<>();
        for (PlanCurso pc : planCursoRepository.findConDetallePorPlan(destino.getPlanEstudio().getId())) {
            if (conNota.contains(pc.getId())) {
                continue;
            }
            RegistroAcademico base = aprobadasPorNombre.get(clave(pc.getCurso().getNombre()));
            if (base != null) {
                salida.add(new Equivalencia(pc.getId(), pc.getCurso().getNombre(), pc.getCiclo().getNumero(), base.getId(),
                        base.getPlanCurso().getCurso().getNombre(), base.getNotaFinal(), base.getPeriodo().getNombre()));
            }
        }
        return salida;
    }

    private void validarPar(Trayectoria origen, Trayectoria destino) {
        if (origen.getId().equals(destino.getId())) {
            throw new ValidacionException("La trayectoria de origen y la de destino deben ser distintas.");
        }
        if (!origen.getEstudiante().getId().equals(destino.getEstudiante().getId())) {
            throw new ValidacionException("Las dos trayectorias deben ser del mismo estudiante.");
        }
    }

    private Trayectoria obtener(Long id) {
        return trayectoriaRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Trayectoria no encontrada: id=" + id));
    }

    private static String clave(String nombre) {
        return Normalizer.normalize(nombre, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").strip();
    }
}
