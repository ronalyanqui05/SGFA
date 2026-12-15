package pe.edu.sigfa.ocr.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.service.EscalaLiteral;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.nota.service.ResultadoPromedio;
import pe.edu.sigfa.ocr.service.ReconocedorReporteCalificaciones.CursoDetectado;
import pe.edu.sigfa.ocr.service.ReconocedorReporteCalificaciones.ReporteDetectado;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.EstadoPlanEstudio;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.repository.PlanCursoRepository;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;

/**
 * Convierte lo que el OCR leyo de un reporte de calificaciones (ver {@link ReconocedorReporteCalificaciones}) en una
 * {@link Propuesta}: a que estudiante, plan, ciclo y periodo corresponde, que curso del plan es cada renglon y si
 * el resultado es lo bastante confiable para guardarlo sin mirarlo ({@link Estado#LISTO}) o necesita revision.
 * Tambien guarda una propuesta confirmada. Lo comparten la importacion de una hoja y la de un PDF con muchas.
 *
 * <p>El OCR es un asistente: nunca guarda nada por si solo. {@link #guardar} solo se llama cuando el usuario
 * confirma, y programa/plan/ciclo/periodo/cursos jamas se crean desde aqui.</p>
 */
@Service
public class ResolutorReporte {

    /** Diferencia tolerada entre el promedio impreso en el reporte y el calculado con los creditos del plan. */
    private static final double TOLERANCIA_PROMEDIO = 0.015;

    private final ProgramaEstudioService programaEstudioService;
    private final PlanEstudioService planEstudioService;
    private final CicloService cicloService;
    private final PeriodoAcademicoService periodoAcademicoService;
    private final PlanCursoRepository planCursoRepository;
    private final RegistroAcademicoService registroAcademicoService;
    private final EstudianteService estudianteService;
    private final EstudianteRepository estudianteRepository;
    private final TrayectoriaService trayectoriaService;

    public ResolutorReporte(ProgramaEstudioService programaEstudioService, PlanEstudioService planEstudioService,
                             CicloService cicloService, PeriodoAcademicoService periodoAcademicoService,
                             PlanCursoRepository planCursoRepository, RegistroAcademicoService registroAcademicoService,
                             EstudianteService estudianteService, EstudianteRepository estudianteRepository,
                             TrayectoriaService trayectoriaService) {
        this.programaEstudioService = programaEstudioService;
        this.planEstudioService = planEstudioService;
        this.cicloService = cicloService;
        this.periodoAcademicoService = periodoAcademicoService;
        this.planCursoRepository = planCursoRepository;
        this.registroAcademicoService = registroAcademicoService;
        this.estudianteService = estudianteService;
        this.estudianteRepository = estudianteRepository;
        this.trayectoriaService = trayectoriaService;
    }

    public enum Estado {
        /** Todo se identifico y cuadra: se puede guardar sin abrirlo. */
        LISTO,
        /** Algo no se pudo identificar o no cuadra (ver {@link Propuesta#avisos()}): hay que mirarlo. */
        REVISAR
    }

    /** Un renglon del reporte: el curso tal como se leyo y el curso del plan al que se empareja (null si no se pudo). */
    public record CursoPropuesto(String nombreDetectado, Double nota, String situacionCodigo, PlanCurso planCurso) {
    }

    /**
     * @param estudiante       el ya registrado con esa matricula, o null si es nuevo (se registrara al guardar).
     * @param promedioCalculado promedio ponderado con los creditos del plan, o null si no hay notas emparejadas.
     * @param avisos            lo que impide guardar sin mirar (si hay alguno, el estado es REVISAR).
     * @param notas             informacion que no bloquea: p.ej. el ciclo se dedujo de los cursos.
     */
    public record Propuesta(String matricula, String apellidoPaterno, String apellidoMaterno, String nombres,
                             Estudiante estudiante, ProgramaEstudio programa, PlanEstudio plan, Ciclo ciclo,
                             PeriodoAcademico periodo, List<CursoPropuesto> cursos, Double promedioImpreso,
                             Double promedioCalculado, List<String> avisos, List<String> notas) {

        public Estado estado() {
            return avisos.isEmpty() ? Estado.LISTO : Estado.REVISAR;
        }

        public boolean esNuevo() {
            return estudiante == null;
        }

        public long cursosEmparejados() {
            return cursos.stream().filter(c -> c.planCurso() != null).count();
        }

        Propuesta conAviso(String aviso) {
            List<String> nuevos = new ArrayList<>(avisos);
            nuevos.add(aviso);
            return new Propuesta(matricula, apellidoPaterno, apellidoMaterno, nombres, estudiante, programa, plan, ciclo,
                    periodo, cursos, promedioImpreso, promedioCalculado, List.copyOf(nuevos), notas);
        }
    }

    /** @param estudianteNuevo true si se registro el estudiante en este guardado. */
    public record ResultadoGuardado(Estudiante estudiante, boolean estudianteNuevo, int notasGuardadas,
                                     Double promedioCalculado) {
    }

    // ---------------------------------------------------------------- proponer

    public Propuesta proponer(ReporteDetectado r) {
        return proponer(r, null);
    }

    /**
     * @param periodoPorDefecto el que se usa si en la hoja no se pudo leer el periodo (en un lote, el del resto de hojas).
     */
    private Propuesta proponer(ReporteDetectado r, PeriodoAcademico periodoPorDefecto) {
        List<String> avisos = new ArrayList<>(r.advertencias());
        List<String> notas = new ArrayList<>();

        Optional<Estudiante> existente = buscarEstudiante(r.matricula());
        String paterno = r.apellidoPaterno();
        String materno = r.apellidoMaterno();
        String nombres = r.nombres();
        if (existente.isPresent()) {
            Estudiante e = existente.get();
            // Los datos ya registrados mandan; pero si el reporte dice un apellido muy distinto, la matricula
            // probablemente se leyo mal y las notas irian a otra persona.
            if (paterno != null && EmparejadorNombres.similitud(paterno, e.getApellidoPaterno()) < 0.6) {
                avisos.add("La matricula " + r.matricula() + " es de " + e.getApellidoPaterno() + " "
                        + vacioSiNulo(e.getApellidoMaterno()) + ", pero el reporte dice " + paterno + ": revise la matricula.");
            }
            paterno = e.getApellidoPaterno();
            materno = e.getApellidoMaterno();
            nombres = e.getNombres();
        } else if (r.matricula() != null) {
            if (paterno == null || paterno.isBlank() || nombres == null || nombres.isBlank()) {
                avisos.add("Estudiante nuevo: faltan el apellido paterno o los nombres.");
            }
        }

        ProgramaEstudio programa = null;
        PlanEstudio plan = null;
        Optional<Trayectoria> trayectoria = existente.flatMap(e -> trayectoriaService.obtenerActiva(e.getId())
                .or(() -> trayectoriaService.listarPorEstudiante(e.getId()).stream().findFirst()));
        if (trayectoria.isPresent()) {
            programa = trayectoria.get().getPrograma();
            plan = trayectoria.get().getPlanEstudio();
        } else {
            programa = programaPorTexto(r.textoCompleto());
            if (programa == null) {
                avisos.add("No se identifico el programa de estudios.");
            } else {
                List<PlanEstudio> activos = planEstudioService.listarPorPrograma(programa.getId()).stream()
                        .filter(p -> p.getEstado() == EstadoPlanEstudio.ACTIVO).toList();
                if (activos.size() == 1) {
                    plan = activos.get(0);
                } else {
                    avisos.add("El programa " + programa.getNombre() + " tiene "
                            + (activos.isEmpty() ? "ningun plan activo" : "varios planes activos") + ": elija el plan.");
                }
            }
        }

        Ciclo ciclo = null;
        if (plan != null) {
            List<Ciclo> ciclosDelPlan = cicloService.listarPorPlan(plan.getId());
            if (r.ciclo() != null) {
                ciclo = ciclosDelPlan.stream().filter(c -> c.getNumero() == r.ciclo()).findFirst().orElse(null);
                if (ciclo == null) {
                    avisos.add("El plan " + plan.getCodigo() + " no tiene el ciclo " + r.ciclo() + ".");
                }
            } else {
                // El "CICLO I" del encabezado es de lo primero que el OCR lee mal; los cursos de la tabla, no.
                ciclo = inferirCiclo(ciclosDelPlan, r.cursos());
                if (ciclo != null) {
                    avisos.remove("No se reconocio el ciclo.");
                    notas.add("El ciclo no se leyo del encabezado: se dedujo de los cursos (" + ciclo.getNombre() + ").");
                }
            }
        }

        PeriodoAcademico periodo = null;
        if (r.periodo() != null) {
            periodo = periodoAcademicoService.listar().stream()
                    .filter(p -> p.getNombre().replaceAll("\\s", "").equalsIgnoreCase(r.periodo())).findFirst().orElse(null);
            if (periodo == null) {
                avisos.add("El periodo " + r.periodo() + " no existe en Catalogos.");
            }
        } else if (periodoPorDefecto != null) {
            periodo = periodoPorDefecto;
            avisos.remove("No se reconocio el periodo academico.");
            notas.add("El periodo no se leyo de la hoja: se uso el del resto del lote (" + periodo.getNombre() + ").");
        }

        List<CursoPropuesto> cursos = emparejarCursos(r.cursos(), ciclo, avisos);
        Double calculado = promedioDe(cursos);
        if (r.promedioReporte() != null && calculado != null
                && Math.abs(r.promedioReporte() - calculado) > TOLERANCIA_PROMEDIO) {
            avisos.add(String.format("El promedio impreso (%.2f) no coincide con el calculado (%.2f): probablemente "
                    + "una nota o un curso se leyo mal.", r.promedioReporte(), calculado));
        }
        if (r.promedioReporte() == null && !cursos.isEmpty()) {
            avisos.add("No se leyo el promedio impreso: no hay con que verificar las notas.");
        }
        if (r.matricula() != null && r.matricula().length() == 7 && existente.isEmpty()) {
            avisos.add("La matricula leida tiene 7 digitos (" + r.matricula() + "): si se perdio un digito, corrijala.");
        }
        if (cursos.isEmpty() && r.advertencias().stream().noneMatch(a -> a.contains("tabla"))) {
            avisos.add("No se leyo ningun curso.");
        }

        return new Propuesta(r.matricula(), paterno, materno, nombres, existente.orElse(null), programa, plan, ciclo,
                periodo, cursos, r.promedioReporte(), calculado, List.copyOf(avisos), List.copyOf(notas));
    }

    /** El ciclo del plan cuyos cursos mas se parecen a los de la hoja (si gana con claridad), o null. */
    private Ciclo inferirCiclo(List<Ciclo> ciclos, List<CursoDetectado> detectados) {
        if (detectados.isEmpty()) {
            return null;
        }
        Ciclo mejor = null;
        long mejorPuntaje = 0;
        long segundo = 0;
        for (Ciclo ciclo : ciclos) {
            List<PlanCurso> delCiclo = planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo.getId());
            long puntaje = detectados.stream()
                    .filter(c -> EmparejadorNombres.mejorCoincidencia(c.nombre(), delCiclo, pc -> pc.getCurso().getNombre())
                            .isPresent()).count();
            if (puntaje > mejorPuntaje) {
                segundo = mejorPuntaje;
                mejorPuntaje = puntaje;
                mejor = ciclo;
            } else if (puntaje > segundo) {
                segundo = puntaje;
            }
        }
        boolean convincente = mejorPuntaje >= Math.max(2, (detectados.size() + 1) / 2) && mejorPuntaje > segundo;
        return convincente ? mejor : null;
    }

    /**
     * Igual que {@link #proponer} para varios reportes (las hojas de un PDF), y ademas marca como {@link Estado#REVISAR}
     * los que repiten estudiante, ciclo y periodo con otra hoja del mismo lote.
     */
    public List<Propuesta> proponerTodos(List<ReporteDetectado> reportes) {
        List<Propuesta> propuestas = new ArrayList<>(reportes.stream().map(this::proponer).toList());
        // Un periodo ilegible en una hoja se completa con el que tienen la mayoria (un lote suele ser de un solo periodo).
        Map<Long, Long> frecuencia = propuestas.stream().map(Propuesta::periodo).filter(java.util.Objects::nonNull)
                .collect(Collectors.groupingBy(PeriodoAcademico::getId, Collectors.counting()));
        var comun = frecuencia.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
        if (comun != null && comun.getValue() >= 2 && comun.getValue() * 10 >= propuestas.size() * 6L) {
            PeriodoAcademico periodoComun = propuestas.stream().map(Propuesta::periodo).filter(java.util.Objects::nonNull)
                    .filter(p -> p.getId().equals(comun.getKey())).findFirst().orElseThrow();
            for (int i = 0; i < propuestas.size(); i++) {
                if (propuestas.get(i).periodo() == null && reportes.get(i).periodo() == null) {
                    propuestas.set(i, proponer(reportes.get(i), periodoComun));
                }
            }
        }
        Map<String, List<Integer>> porClave = new HashMap<>();
        for (int i = 0; i < propuestas.size(); i++) {
            Propuesta p = propuestas.get(i);
            if (p.matricula() != null && p.ciclo() != null && p.periodo() != null) {
                porClave.computeIfAbsent(p.matricula() + "|" + p.ciclo().getId() + "|" + p.periodo().getId(),
                        k -> new ArrayList<>()).add(i);
            }
        }
        for (List<Integer> indices : porClave.values()) {
            if (indices.size() > 1) {
                for (int i : indices) {
                    propuestas.set(i, propuestas.get(i).conAviso("Otra hoja del lote trae el mismo estudiante, ciclo y periodo."));
                }
            }
        }
        return propuestas;
    }

    private List<CursoPropuesto> emparejarCursos(List<CursoDetectado> detectados, Ciclo ciclo, List<String> avisos) {
        List<PlanCurso> delCiclo = ciclo == null ? List.of() : planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo.getId());
        Set<Long> usados = new HashSet<>();
        List<CursoPropuesto> resultado = new ArrayList<>();
        for (CursoDetectado c : detectados) {
            PlanCurso planCurso = delCiclo.isEmpty() ? null
                    : EmparejadorNombres.mejorCoincidencia(c.nombre(), delCiclo, pc -> pc.getCurso().getNombre()).orElse(null);
            if (planCurso != null && !usados.add(planCurso.getId())) {
                avisos.add("\"" + c.nombre() + "\" se emparejo con un curso que ya tiene otra fila.");
                planCurso = null;
            } else if (planCurso == null && ciclo != null) {
                avisos.add("\"" + c.nombre() + "\": no se identifico el curso del plan.");
            }
            if (c.nota() == null) {
                avisos.add("\"" + c.nombre() + "\": sin nota.");
            } else if (c.nota() < 0 || c.nota() > 20) {
                avisos.add("\"" + c.nombre() + "\": nota fuera de 0-20 (" + c.nota() + ").");
            } else if (c.situacion() != null && contradice(c.situacion(), EscalaLiteral.codigoPara(c.nota()))) {
                avisos.add("\"" + c.nombre() + "\": el reporte dice " + c.situacion() + " pero la nota " + c.nota()
                        + " corresponde a " + EscalaLiteral.codigoPara(c.nota()) + ".");
            }
            String situacion = c.situacion() != null ? c.situacion()
                    : (c.nota() == null ? null : EscalaLiteral.codigoPara(c.nota()));
            resultado.add(new CursoPropuesto(c.nombre(), c.nota(), situacion, planCurso));
        }
        return resultado;
    }

    private static final List<String> NIVELES = List.of(EscalaLiteral.PREVIO_INICIO, EscalaLiteral.INICIO,
            EscalaLiteral.PROCESO, EscalaLiteral.LOGRADO, EscalaLiteral.DESTACADO);

    /**
     * La situacion leida contradice a la nota solo si difieren en mas de un nivel: un nivel de diferencia es lo normal
     * en el borde entre dos situaciones (la escala de cada institucion puede cortar una nota arriba o abajo), y las
     * notas mal leidas ya las delata el promedio impreso.
     */
    private static boolean contradice(String leida, String segunNota) {
        int a = NIVELES.indexOf(leida);
        int b = NIVELES.indexOf(segunNota);
        return a >= 0 && b >= 0 && Math.abs(a - b) > 1;
    }

    private static Double promedioDe(List<CursoPropuesto> cursos) {
        double suma = 0;
        int creditos = 0;
        for (CursoPropuesto c : cursos) {
            if (c.planCurso() != null && c.nota() != null) {
                int cr = c.planCurso().getCurso().getCreditos();
                suma += c.nota() * cr;
                creditos += cr;
            }
        }
        return creditos == 0 ? null : suma / creditos;
    }

    private ProgramaEstudio programaPorTexto(String texto) {
        ProgramaEstudio mejor = null;
        double mejorPuntaje = 0;
        for (ProgramaEstudio programa : programaEstudioService.listar()) {
            double puntaje = EmparejadorNombres.cobertura(programa.getNombre(), texto);
            if (puntaje > mejorPuntaje) {
                mejorPuntaje = puntaje;
                mejor = programa;
            }
        }
        return mejorPuntaje >= 0.8 ? mejor : null;
    }

    private Optional<Estudiante> buscarEstudiante(String matricula) {
        if (matricula == null || matricula.isBlank()) {
            return Optional.empty();
        }
        return estudianteRepository.findByDni(matricula.trim()).or(() -> estudianteRepository.findByCodigo(matricula.trim()));
    }

    // ------------------------------------------------------------------ guardar

    /**
     * Guarda una propuesta ya confirmada por el usuario: registra al estudiante si es nuevo, usa (o inicia) su
     * trayectoria en el plan y guarda las notas del ciclo y periodo.
     *
     * @throws ValidacionException si falta algo imprescindible o el estudiante no se puede registrar.
     */
    public ResultadoGuardado guardar(Propuesta p) {
        if (p.matricula() == null || p.matricula().isBlank() || p.programa() == null || p.plan() == null
                || p.ciclo() == null || p.periodo() == null) {
            throw new ValidacionException("Faltan datos para guardar (matricula, programa, plan, ciclo o periodo).");
        }
        Map<String, SituacionAcademica> situaciones = registroAcademicoService.listarSituaciones().stream()
                .collect(Collectors.toMap(SituacionAcademica::getCodigo, Function.identity(), (a, b) -> a));
        List<ItemNota> items = new ArrayList<>();
        for (CursoPropuesto c : p.cursos()) {
            if (c.planCurso() == null || c.nota() == null) {
                continue;
            }
            SituacionAcademica situacion = situaciones.get(c.situacionCodigo() != null ? c.situacionCodigo()
                    : EscalaLiteral.codigoPara(c.nota()));
            if (situacion == null) {
                throw new ValidacionException("Falta la escala literal en la base de datos (situaciones DESTACADO/LOGRADO/...).");
            }
            items.add(new ItemNota(c.planCurso().getId(), c.nota(), situacion.getId(), null));
        }
        if (items.isEmpty()) {
            throw new ValidacionException("No hay ninguna nota emparejada con un curso del plan.");
        }

        boolean nuevo = p.estudiante() == null && buscarEstudiante(p.matricula()).isEmpty();
        Estudiante estudiante = p.estudiante() != null ? p.estudiante()
                : buscarEstudiante(p.matricula()).orElseGet(() -> crearEstudiante(p));
        Trayectoria trayectoria = trayectoriaService.listarPorEstudiante(estudiante.getId()).stream()
                .filter(t -> t.getPlanEstudio().getId().equals(p.plan().getId()))
                .findFirst()
                .orElseGet(() -> trayectoriaService.iniciar(estudiante.getId(), p.programa().getId(), p.plan().getId(),
                        null, "Importado desde Reporte de calificaciones (OCR)"));
        registroAcademicoService.guardarMasivo(trayectoria.getId(), p.periodo().getId(), items);

        ResultadoPromedio promedio = registroAcademicoService.calcularPromedio(trayectoria.getId(), p.ciclo().getId(),
                p.periodo().getId());
        return new ResultadoGuardado(estudiante, nuevo, items.size(), promedio.promedio());
    }

    private Estudiante crearEstudiante(Propuesta p) {
        if (p.apellidoPaterno() == null || p.apellidoPaterno().isBlank() || p.nombres() == null || p.nombres().isBlank()) {
            throw new ValidacionException("Estudiante nuevo: faltan el apellido paterno o los nombres.");
        }
        String materno = p.apellidoMaterno() == null || p.apellidoMaterno().isBlank() ? null : p.apellidoMaterno().trim();
        return estudianteService.crear(p.matricula().trim(), p.matricula().trim(), p.nombres().trim(),
                p.apellidoPaterno().trim(), materno, null, null, null, null, null);
    }

    private static String vacioSiNulo(String texto) {
        return texto == null ? "" : texto;
    }
}
