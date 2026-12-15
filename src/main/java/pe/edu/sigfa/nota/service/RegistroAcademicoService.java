package pe.edu.sigfa.nota.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.nota.domain.RegistroAcademico;
import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.repository.RegistroAcademicoRepository;
import pe.edu.sigfa.nota.repository.SituacionAcademicaRepository;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.repository.PeriodoAcademicoRepository;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.repository.CicloRepository;
import pe.edu.sigfa.programa.repository.PlanCursoRepository;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.repository.TrayectoriaRepository;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Abierto a cualquier usuario autenticado (ADMIN u OPERADOR), igual que
 * EstudianteService/TrayectoriaService: es operacion diaria.
 */
@Service
public class RegistroAcademicoService {

    private final RegistroAcademicoRepository registroAcademicoRepository;
    private final TrayectoriaRepository trayectoriaRepository;
    private final CicloRepository cicloRepository;
    private final PlanCursoRepository planCursoRepository;
    private final PeriodoAcademicoRepository periodoAcademicoRepository;
    private final SituacionAcademicaRepository situacionAcademicaRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;
    private final ClaveEdicionNotasService claveEdicionService;

    public RegistroAcademicoService(RegistroAcademicoRepository registroAcademicoRepository,
                                     TrayectoriaRepository trayectoriaRepository, CicloRepository cicloRepository,
                                     PlanCursoRepository planCursoRepository,
                                     PeriodoAcademicoRepository periodoAcademicoRepository,
                                     SituacionAcademicaRepository situacionAcademicaRepository,
                                     SesionActual sesionActual, AuditoriaService auditoriaService,
                                     ClaveEdicionNotasService claveEdicionService) {
        this.claveEdicionService = claveEdicionService;
        this.registroAcademicoRepository = registroAcademicoRepository;
        this.trayectoriaRepository = trayectoriaRepository;
        this.cicloRepository = cicloRepository;
        this.planCursoRepository = planCursoRepository;
        this.periodoAcademicoRepository = periodoAcademicoRepository;
        this.situacionAcademicaRepository = situacionAcademicaRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public List<SituacionAcademica> listarSituaciones() {
        sesionActual.requerirAutenticacion();
        return situacionAcademicaRepository.findByActivoTrueOrderByNombreAsc();
    }

    public List<FilaRegistro> listarParaRegistro(Long trayectoriaId, Long cicloId, Long periodoId) {
        sesionActual.requerirAutenticacion();
        Trayectoria trayectoria = obtenerTrayectoriaOLanzar(trayectoriaId);
        Ciclo ciclo = validarCicloDelPlan(cicloId, trayectoria);

        List<PlanCurso> planCursos = planCursoRepository.findConDetallePorCiclo(ciclo.getId());
        Map<Long, RegistroAcademico> porCurso = new HashMap<>();
        registroAcademicoRepository.findConDetalleDeTrayectoriaEnPeriodo(trayectoriaId, periodoId)
                .forEach(r -> porCurso.put(r.getPlanCurso().getId(), r));
        return planCursos.stream().map(pc -> new FilaRegistro(pc, porCurso.get(pc.getId()))).toList();
    }

    /** Todas las notas de una trayectoria (de cualquier periodo), con curso, ciclo y periodo ya cargados. */
    public List<RegistroAcademico> listarTodasDeTrayectoria(Long trayectoriaId) {
        sesionActual.requerirAutenticacion();
        obtenerTrayectoriaOLanzar(trayectoriaId);
        return registroAcademicoRepository.findConDetalleDeTrayectoria(trayectoriaId);
    }

    /**
     * Cuantas notas YA registradas (en este periodo) cambiarian con estos items: nota, situacion u observacion distintas. Las
     * notas nuevas no cuentan. La pantalla de notas lo usa para pedir la contrasena solo cuando se edita algo existente.
     */
    @Transactional(readOnly = true)
    public int contarEdiciones(Long trayectoriaId, Long periodoId, List<ItemNota> items) {
        sesionActual.requerirAutenticacion();
        Map<Long, RegistroAcademico> existentes = new HashMap<>();
        registroAcademicoRepository.findConDetalleDeTrayectoriaEnPeriodo(trayectoriaId, periodoId)
                .forEach(r -> existentes.put(r.getPlanCurso().getId(), r));
        int ediciones = 0;
        for (ItemNota item : items) {
            RegistroAcademico registro = item.situacionId() == null ? null : existentes.get(item.planCursoId());
            if (registro != null && cambiaRegistro(registro, item, item.situacionId())) {
                ediciones++;
            }
        }
        return ediciones;
    }

    /**
     * Guarda como {@link #guardarMasivo}, pero si algun item modifica una nota ya registrada exige la clave de edicion de notas
     * (distinta de la contrasena de acceso). Agregar notas nuevas no la pide.
     */
    @Transactional(noRollbackFor = ValidacionException.class)
    public void guardarMasivoVerificado(Long trayectoriaId, Long periodoId, List<ItemNota> items, String clave) {
        if (contarEdiciones(trayectoriaId, periodoId, items) > 0) {
            claveEdicionService.verificar(clave);
        }
        guardarMasivo(trayectoriaId, periodoId, items);
    }

    private static boolean cambiaRegistro(RegistroAcademico registro, ItemNota item, Long situacionId) {
        boolean cambioObservacion = item.observacionEditable()
                && !Objects.equals(textoONulo(registro.getObservacion()), textoONulo(item.observacion()));
        return !Objects.equals(registro.getNotaFinal(), item.notaFinal())
                || !registro.getSituacion().getId().equals(situacionId) || cambioObservacion;
    }

    @Transactional
    public void guardarMasivo(Long trayectoriaId, Long periodoId, List<ItemNota> items) {
        sesionActual.requerirAutenticacion();
        Trayectoria trayectoria = obtenerTrayectoriaOLanzar(trayectoriaId);
        PeriodoAcademico periodo = periodoAcademicoRepository.findById(periodoId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Periodo no encontrado: id=" + periodoId));

        List<ItemNota> validos = items.stream().filter(i -> i.situacionId() != null).toList();
        if (validos.isEmpty()) {
            return;
        }

        // Una consulta por tipo de dato en vez de 3-4 por cada nota: el lote entero se resuelve en memoria.
        Map<Long, RegistroAcademico> existentes = new HashMap<>();
        registroAcademicoRepository.findConDetalleDeTrayectoriaEnPeriodo(trayectoriaId, periodoId)
                .forEach(r -> existentes.put(r.getPlanCurso().getId(), r));
        Map<Long, PlanCurso> planCursos = new HashMap<>();
        planCursoRepository.findConDetallePorIds(validos.stream().map(ItemNota::planCursoId).distinct().toList())
                .forEach(pc -> planCursos.put(pc.getId(), pc));
        Map<Long, SituacionAcademica> situaciones = new HashMap<>();
        situacionAcademicaRepository.findAllById(validos.stream().map(ItemNota::situacionId).distinct().toList())
                .forEach(sa -> situaciones.put(sa.getId(), sa));
        Usuario actor = sesionActual.obtenerUsuarioActual().orElse(null);

        for (ItemNota item : validos) {
            guardarUno(trayectoria, periodo, item, planCursos, situaciones, existentes, actor);
        }
    }

    /**
     * Igual que {@link #listarParaRegistro} pero sin filtrar por periodo:
     * para cada curso del ciclo devuelve su registro VIGENTE (el mas
     * reciente por fecha_registro), sin importar en que periodo se
     * registro. Usado por la ficha academica (Fase 10), que muestra el
     * estado actual de cada curso, no el de un periodo especifico -- un
     * curso desaprobado y luego recuperado en otro periodo debe mostrar
     * solo la nota de la recuperacion.
     */
    public List<FilaRegistro> listarVigentesPorCiclo(Long trayectoriaId, Long cicloId) {
        sesionActual.requerirAutenticacion();
        Trayectoria trayectoria = obtenerTrayectoriaOLanzar(trayectoriaId);
        Ciclo ciclo = validarCicloDelPlan(cicloId, trayectoria);

        List<PlanCurso> planCursos = planCursoRepository.findConDetallePorCiclo(ciclo.getId());
        Map<Long, RegistroAcademico> vigentes = new HashMap<>();
        registroAcademicoRepository.findConDetalleDeTrayectoria(trayectoriaId).stream()
                .collect(java.util.stream.Collectors.groupingBy(r -> r.getPlanCurso().getId()))
                .forEach((cursoId, registros) -> vigentes.put(cursoId, elegirVigente(registros)));
        return planCursos.stream().map(pc -> new FilaRegistro(pc, vigentes.get(pc.getId()))).toList();
    }

    /** Promedio ponderado del ciclo completo (no de un periodo especifico) -- ver {@link #listarVigentesPorCiclo}. */
    public ResultadoPromedio calcularPromedioCiclo(Long trayectoriaId, Long cicloId) {
        return calcularPromedioDeFilas(listarVigentesPorCiclo(trayectoriaId, cicloId));
    }

    /**
     * Promedio ponderado acumulado de TODOS los ciclos del plan (no de uno
     * solo) -- usado por el orden de merito (Fase 14) para rankear por
     * desempeño general de la trayectoria, no de un ciclo puntual.
     */
    public ResultadoPromedio calcularPromedioGeneral(Long trayectoriaId) {
        sesionActual.requerirAutenticacion();
        Trayectoria trayectoria = obtenerTrayectoriaOLanzar(trayectoriaId);
        List<Ciclo> ciclos = cicloRepository.findByPlanEstudioIdOrderByOrdenAsc(trayectoria.getPlanEstudio().getId());
        List<FilaRegistro> todasLasFilas = ciclos.stream()
                .flatMap(ciclo -> listarVigentesPorCiclo(trayectoriaId, ciclo.getId()).stream())
                .toList();
        return calcularPromedioDeFilas(todasLasFilas);
    }

    public ResultadoPromedio calcularPromedio(Long trayectoriaId, Long cicloId, Long periodoId) {
        return calcularPromedioDeFilas(listarParaRegistro(trayectoriaId, cicloId, periodoId));
    }

    private ResultadoPromedio calcularPromedioDeFilas(List<FilaRegistro> filas) {
        double sumaPonderada = 0;
        int totalCreditos = 0;
        for (FilaRegistro fila : filas) {
            RegistroAcademico registro = fila.registro();
            if (registro != null && registro.getNotaFinal() != null && registro.getSituacion().isCuentaParaPromedio()) {
                int creditos = fila.planCurso().getCurso().getCreditos();
                sumaPonderada += registro.getNotaFinal() * creditos;
                totalCreditos += creditos;
            }
        }
        Double promedio = totalCreditos == 0 ? null : Promedios.truncar2(sumaPonderada, totalCreditos);
        return new ResultadoPromedio(sumaPonderada, totalCreditos, promedio);
    }

    private void guardarUno(Trayectoria trayectoria, PeriodoAcademico periodo, ItemNota item,
                            Map<Long, PlanCurso> planCursos, Map<Long, SituacionAcademica> situaciones,
                            Map<Long, RegistroAcademico> existentes, Usuario actor) {
        PlanCurso planCurso = planCursos.get(item.planCursoId());
        if (planCurso == null) {
            throw new EntidadNoEncontradaException("Curso del plan no encontrado: id=" + item.planCursoId());
        }
        if (!planCurso.getPlanEstudio().getId().equals(trayectoria.getPlanEstudio().getId())) {
            throw new ValidacionException("El curso seleccionado no pertenece al plan de estudio de la trayectoria.");
        }
        validarNota(item.notaFinal());
        SituacionAcademica situacion = situaciones.get(item.situacionId());
        if (situacion == null) {
            throw new EntidadNoEncontradaException("Situacion no encontrada: id=" + item.situacionId());
        }

        Optional<RegistroAcademico> existente = Optional.ofNullable(existentes.get(planCurso.getId()));

        if (existente.isPresent()) {
            RegistroAcademico registro = existente.get();
            Double notaAnterior = registro.getNotaFinal();
            SituacionAcademica situacionAnterior = registro.getSituacion();
            if (!cambiaRegistro(registro, item, situacion.getId())) {
                return;
            }
            registro.setNotaFinal(item.notaFinal());
            registro.setSituacion(situacion);
            if (item.observacionEditable() || item.observacion() != null) {
                registro.setObservacion(textoONulo(item.observacion()));
            }   // si no, la observacion que ya tenia la nota se conserva
            registro.setUsuario(actor);
            auditoriaService.registrar(actor, "EDITAR_NOTA", "registros_academicos", registro.getId().toString(),
                    "curso=" + planCurso.getCurso().getCodigo()
                            + ", nota_anterior=" + notaAnterior + ", nota_nueva=" + item.notaFinal()
                            + ", situacion_anterior=" + situacionAnterior.getCodigo()
                            + ", situacion_nueva=" + situacion.getCodigo());
        } else {
            RegistroAcademico nuevo = new RegistroAcademico(trayectoria, planCurso, periodo, item.notaFinal(),
                    situacion, item.observacion(), actor);
            registroAcademicoRepository.save(nuevo);
            existentes.put(planCurso.getId(), nuevo);
            auditoriaService.registrar(actor, "CREAR_NOTA", "registros_academicos", nuevo.getId().toString(),
                    "curso=" + planCurso.getCurso().getCodigo() + ", nota=" + item.notaFinal()
                            + ", situacion=" + situacion.getCodigo());
        }
    }

    private static String textoONulo(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    /**
     * El registro vigente de un curso: el mas reciente por periodo (y por orden de carga dentro del periodo) que tenga nota; si
     * ninguno tiene nota, el mas reciente. Asi un registro posterior sin nota (p. ej. solo una situacion) no oculta la nota
     * que el curso si tiene.
     */
    private static RegistroAcademico elegirVigente(List<RegistroAcademico> registros) {
        java.util.Comparator<RegistroAcademico> cronologico = java.util.Comparator
                .comparingInt((RegistroAcademico r) -> pe.edu.sigfa.periodo.service.OrdenPeriodo.de(r.getPeriodo()))
                .thenComparing(RegistroAcademico::getId);
        return registros.stream().filter(r -> r.getNotaFinal() != null).max(cronologico)
                .orElseGet(() -> registros.stream().max(cronologico).orElseThrow());
    }

    private Ciclo validarCicloDelPlan(Long cicloId, Trayectoria trayectoria) {
        Ciclo ciclo = cicloRepository.findById(cicloId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Ciclo no encontrado: id=" + cicloId));
        if (!ciclo.getPlanEstudio().getId().equals(trayectoria.getPlanEstudio().getId())) {
            throw new ValidacionException("El ciclo seleccionado no pertenece al plan de estudio de la trayectoria.");
        }
        return ciclo;
    }

    private Trayectoria obtenerTrayectoriaOLanzar(Long trayectoriaId) {
        return trayectoriaRepository.findById(trayectoriaId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Trayectoria no encontrada: id=" + trayectoriaId));
    }

    private void validarNota(Double nota) {
        if (nota != null && (nota < 0 || nota > 20)) {
            throw new ValidacionException("La nota debe estar entre 0 y 20.");
        }
    }
}
