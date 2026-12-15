package pe.edu.sigfa.reporte.service;

import java.text.Collator;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.ficha.service.TituloCiclo;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.nota.domain.RegistroAcademico;
import pe.edu.sigfa.nota.service.Promedios;
import pe.edu.sigfa.nota.repository.RegistroAcademicoRepository;
import pe.edu.sigfa.nota.service.EscalaLiteral;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.repository.PeriodoAcademicoRepository;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.repository.CicloRepository;
import pe.edu.sigfa.programa.repository.PlanCursoRepository;
import pe.edu.sigfa.programa.repository.PlanEstudioRepository;
import pe.edu.sigfa.programa.repository.ProgramaEstudioRepository;
import pe.edu.sigfa.reporte.service.TablaReporte.Grupo;
import pe.edu.sigfa.trayectoria.domain.EstadoTrayectoria;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.repository.TrayectoriaRepository;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Reportes internos sobre las notas cargadas: acta consolidada, resultados por curso, riesgo y promocion, y control de
 * lo que falta cargar. Cada metodo devuelve una {@link TablaReporte} (la pantalla, el Excel y el PDF la leen igual).
 *
 * <p>Solo lectura; lo puede usar cualquier usuario autenticado (administrador u operador). Las reglas de aprobacion y
 * promocion estan en {@link ReglasAcademicas}.</p>
 */
@Service
@Transactional(readOnly = true)
public class ReporteService {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ProgramaEstudioRepository programaRepository;
    private final PlanEstudioRepository planRepository;
    private final CicloRepository cicloRepository;
    private final PeriodoAcademicoRepository periodoRepository;
    private final PlanCursoRepository planCursoRepository;
    private final RegistroAcademicoRepository registroRepository;
    private final TrayectoriaRepository trayectoriaRepository;
    private final InstitucionService institucionService;
    private final SesionActual sesionActual;
    private final Collator collator = Collator.getInstance(Locale.forLanguageTag("es"));

    public ReporteService(ProgramaEstudioRepository programaRepository, PlanEstudioRepository planRepository,
                           CicloRepository cicloRepository, PeriodoAcademicoRepository periodoRepository,
                           PlanCursoRepository planCursoRepository, RegistroAcademicoRepository registroRepository,
                           TrayectoriaRepository trayectoriaRepository, InstitucionService institucionService,
                           SesionActual sesionActual) {
        this.programaRepository = programaRepository;
        this.planRepository = planRepository;
        this.cicloRepository = cicloRepository;
        this.periodoRepository = periodoRepository;
        this.planCursoRepository = planCursoRepository;
        this.registroRepository = registroRepository;
        this.trayectoriaRepository = trayectoriaRepository;
        this.institucionService = institucionService;
        this.sesionActual = sesionActual;
        this.collator.setStrength(Collator.SECONDARY);
    }

    // ------------------------------------------------------------------ catalogos para los filtros

    public List<ProgramaEstudio> listarProgramas() {
        sesionActual.requerirAutenticacion();
        return programaRepository.findAll().stream().sorted(Comparator.comparing(ProgramaEstudio::getNombre)).toList();
    }

    public List<PlanEstudio> listarPlanes(Long programaId) {
        sesionActual.requerirAutenticacion();
        return planRepository.findByProgramaId(programaId);
    }

    public List<Ciclo> listarCiclos(Long planId) {
        sesionActual.requerirAutenticacion();
        return cicloRepository.findByPlanEstudioIdOrderByOrdenAsc(planId);
    }

    /** Del mas reciente al mas antiguo. */
    public List<PeriodoAcademico> listarPeriodos() {
        sesionActual.requerirAutenticacion();
        return periodoRepository.findAll().stream()
                .sorted(Comparator.comparingInt(PeriodoAcademico::getAnio).thenComparing(PeriodoAcademico::getNombre).reversed())
                .toList();
    }

    public String nombreInstitucion() {
        return institucionService.obtenerPrincipal().map(i -> i.getNombre()).orElse("");
    }

    // ------------------------------------------------------------------ 1. acta consolidada

    /**
     * Nomina de los estudiantes con notas en el ciclo y periodo, con la situacion, la nota y el puntaje (nota x
     * creditos) de cada curso: el mismo formato que lee el OCR de actas, para poder imprimirla y volver a cargarla.
     */
    public TablaReporte actaConsolidada(Long planId, Long cicloId, Long periodoId) {
        Contexto c = contexto(planId, cicloId, periodoId);
        Map<Estudiante, Map<Long, RegistroAcademico>> porEstudiante = notasPorEstudiante(c);

        List<String> columnas = new ArrayList<>(List.of("N°", "N° Matricula", "Apellido paterno", "Apellido materno", "Nombres"));
        List<Integer> anchos = new ArrayList<>(List.of(4, 10, 14, 14, 18));
        List<Boolean> numericas = new ArrayList<>(List.of(true, false, false, false, false));
        List<Grupo> grupos = new ArrayList<>(List.of(new Grupo("", 1), new Grupo("", 1), new Grupo("", 1), new Grupo("", 1),
                new Grupo("", 1)));
        for (PlanCurso pc : c.cursos()) {
            grupos.add(new Grupo(pc.getCurso().getNombre() + " (" + pc.getCurso().getCreditos() + " cred.)", 3));
            columnas.addAll(List.of("Sit.", "Nota", "PTJ"));
            anchos.addAll(List.of(4, 5, 6));
            numericas.addAll(List.of(false, true, true));
        }
        grupos.add(new Grupo("TOTAL", 3));
        columnas.addAll(List.of("Cred.", "PTJ", "Prom."));
        anchos.addAll(List.of(5, 6, 6));
        numericas.addAll(List.of(true, true, true));

        List<List<String>> filas = new ArrayList<>();
        double[] sumaNotaPorCurso = new double[c.cursos().size()];
        int[] cantidadPorCurso = new int[c.cursos().size()];
        int numero = 1;
        for (var entrada : estudiantesOrdenados(porEstudiante)) {
            Estudiante e = entrada.getKey();
            List<String> fila = new ArrayList<>(List.of(String.valueOf(numero++), matricula(e),
                    nz(e.getApellidoPaterno()), nz(e.getApellidoMaterno()), nz(e.getNombres())));
            double ptjTotal = 0;
            int credTotal = 0;
            for (int i = 0; i < c.cursos().size(); i++) {
                PlanCurso pc = c.cursos().get(i);
                RegistroAcademico r = entrada.getValue().get(pc.getId());
                if (r == null) {
                    fila.addAll(List.of("", "", ""));
                    continue;
                }
                fila.add(letra(r.getSituacion().getCodigo(), r.getSituacion().getNombre()));
                if (r.getNotaFinal() == null) {
                    fila.addAll(List.of("", ""));
                    continue;
                }
                double ptj = r.getNotaFinal() * pc.getCurso().getCreditos();
                fila.add(num(r.getNotaFinal()));
                fila.add(num(ptj));
                sumaNotaPorCurso[i] += r.getNotaFinal();
                cantidadPorCurso[i]++;
                if (r.getSituacion().isCuentaParaPromedio()) {
                    ptjTotal += ptj;
                    credTotal += pc.getCurso().getCreditos();
                }
            }
            fila.add(credTotal == 0 ? "" : String.valueOf(credTotal));
            fila.add(credTotal == 0 ? "" : num(ptjTotal));
            fila.add(credTotal == 0 ? "-" : dos(Promedios.truncar2(ptjTotal, credTotal)));
            filas.add(fila);
        }
        if (!filas.isEmpty()) {
            List<String> promedio = new ArrayList<>(List.of("", "", "PROMEDIO DEL CURSO", "", ""));
            for (int i = 0; i < c.cursos().size(); i++) {
                promedio.addAll(List.of("", cantidadPorCurso[i] == 0 ? "-" : dos(sumaNotaPorCurso[i] / cantidadPorCurso[i]), ""));
            }
            promedio.addAll(List.of("", "", ""));
            filas.add(promedio);
        }

        List<String> subtitulo = encabezado(c);
        subtitulo.add("Estudiantes: " + porEstudiante.size());
        return new TablaReporte("ACTA CONSOLIDADA DE NOTAS", subtitulo, grupos, columnas, anchos, numericas, filas,
                List.of("Sit.: D Destacado, L Logrado, E En proceso, I Inicio, P Previo al inicio, T Retirado. "
                        + "PTJ = nota x creditos. Prom. = promedio ponderado del ciclo."), true);
    }

    // ------------------------------------------------------------------ 2. resultados por curso

    public TablaReporte resultadosPorCurso(Long planId, Long cicloId, Long periodoId) {
        Contexto c = contexto(planId, cicloId, periodoId);
        Map<Long, List<RegistroAcademico>> porCurso = c.registros().stream()
                .collect(Collectors.groupingBy(r -> r.getPlanCurso().getId()));

        List<String> columnas = List.of("N°", "Curso", "Cred.", "Evaluados", "Destacado", "Logrado", "En proceso", "Inicio",
                "Previo", "Aprobados", "Desaprobados", "% Aprob.", "Promedio", "Min.", "Max.");
        List<Integer> anchos = List.of(3, 30, 4, 6, 6, 6, 6, 5, 5, 6, 7, 6, 6, 4, 4);
        List<Boolean> numericas = List.of(true, false, true, true, true, true, true, true, true, true, true, true, true, true, true);

        List<List<String>> filas = new ArrayList<>();
        int[] totales = new int[9];   // evaluados, D, L, E, I, P, aprobados, desaprobados, con nota
        int n = 1;
        for (PlanCurso pc : c.cursos()) {
            List<RegistroAcademico> regs = porCurso.getOrDefault(pc.getId(), List.of());
            int[] cont = new int[9];
            double suma = 0;
            Double min = null;
            Double max = null;
            for (RegistroAcademico r : regs) {
                cont[0]++;
                switch (r.getSituacion().getCodigo()) {
                    case EscalaLiteral.DESTACADO -> cont[1]++;
                    case EscalaLiteral.LOGRADO -> cont[2]++;
                    case EscalaLiteral.PROCESO -> cont[3]++;
                    case EscalaLiteral.INICIO -> cont[4]++;
                    case EscalaLiteral.PREVIO_INICIO -> cont[5]++;
                    default -> { }
                }
                Double nota = r.getNotaFinal();
                if (nota != null) {
                    cont[8]++;
                    suma += nota;
                    min = min == null ? nota : Math.min(min, nota);
                    max = max == null ? nota : Math.max(max, nota);
                    if (ReglasAcademicas.aprobada(nota)) {
                        cont[6]++;
                    } else {
                        cont[7]++;
                    }
                }
            }
            for (int i = 0; i < totales.length; i++) {
                totales[i] += cont[i];
            }
            filas.add(List.of(String.valueOf(n++), pc.getCurso().getNombre(), String.valueOf(pc.getCurso().getCreditos()),
                    String.valueOf(cont[0]), String.valueOf(cont[1]), String.valueOf(cont[2]), String.valueOf(cont[3]),
                    String.valueOf(cont[4]), String.valueOf(cont[5]), String.valueOf(cont[6]), String.valueOf(cont[7]),
                    cont[8] == 0 ? "-" : porcentaje(cont[6], cont[8]), cont[8] == 0 ? "-" : dos(suma / cont[8]),
                    min == null ? "-" : num(min), max == null ? "-" : num(max)));
        }
        filas.add(List.of("", "TOTAL", "", String.valueOf(totales[0]), String.valueOf(totales[1]), String.valueOf(totales[2]),
                String.valueOf(totales[3]), String.valueOf(totales[4]), String.valueOf(totales[5]), String.valueOf(totales[6]),
                String.valueOf(totales[7]), totales[8] == 0 ? "-" : porcentaje(totales[6], totales[8]), "", "", ""));

        return new TablaReporte("CUADRO DE RESULTADOS POR CURSO", encabezado(c), null, columnas, anchos, numericas, filas,
                List.of("Aprobado = nota " + (int) ReglasAcademicas.NOTA_MINIMA_APROBATORIA + " o mas. "
                        + "Evaluados = estudiantes con registro en el curso."), false);
    }

    // ------------------------------------------------------------------ 3. riesgo y promocion

    public TablaReporte riesgoYPromocion(Long planId, Long cicloId, Long periodoId) {
        Contexto c = contexto(planId, cicloId, periodoId);
        Map<Estudiante, Map<Long, RegistroAcademico>> porEstudiante = notasPorEstudiante(c);
        int creditosCiclo = c.cursos().stream().mapToInt(pc -> pc.getCurso().getCreditos()).sum();

        record Fila(int orden, Estudiante e, List<String> celdas) {
        }
        List<Fila> filas = new ArrayList<>();
        for (var entrada : estudiantesOrdenados(porEstudiante)) {
            Map<Long, RegistroAcademico> notas = entrada.getValue();
            int aprobados = 0;
            int faltantes = 0;
            int evaluados = 0;
            double ptj = 0;
            int credConNota = 0;
            List<String> desaprobados = new ArrayList<>();
            List<String> sinNota = new ArrayList<>();
            for (PlanCurso pc : c.cursos()) {
                RegistroAcademico r = notas.get(pc.getId());
                Double nota = r == null ? null : r.getNotaFinal();
                if (nota == null) {
                    faltantes += pc.getCurso().getCreditos();
                    sinNota.add(pc.getCurso().getNombre());
                    continue;
                }
                evaluados++;
                if (r.getSituacion().isCuentaParaPromedio()) {
                    ptj += nota * pc.getCurso().getCreditos();
                    credConNota += pc.getCurso().getCreditos();
                }
                if (ReglasAcademicas.aprobada(nota)) {
                    aprobados += pc.getCurso().getCreditos();
                } else {
                    desaprobados.add(pc.getCurso().getNombre() + " (" + num(nota) + ")");
                }
            }
            double pct = creditosCiclo == 0 ? 0 : (double) aprobados / creditosCiclo;
            double potencial = creditosCiclo == 0 ? 0 : (double) (aprobados + faltantes) / creditosCiclo;
            String promocion;
            String riesgo;
            int orden;
            List<String> detalle = new ArrayList<>();
            if (pct >= ReglasAcademicas.PORCENTAJE_PROMOCION) {
                promocion = "PROMUEVE";
                riesgo = desaprobados.isEmpty() ? "BAJO" : "MEDIO";
                orden = desaprobados.isEmpty() ? 3 : 2;
            } else if (potencial < ReglasAcademicas.PORCENTAJE_PROMOCION) {
                promocion = "NO PROMUEVE";
                riesgo = "ALTO";
                orden = 0;
                detalle.add("Aun aprobando lo que falta no llega al 75% de creditos");
            } else {
                promocion = "POR DEFINIR";
                riesgo = "INCOMPLETO";
                orden = 1;
            }
            if (!desaprobados.isEmpty()) {
                detalle.add("Desaprobado en: " + String.join(", ", desaprobados));
            }
            if (!sinNota.isEmpty()) {
                detalle.add("Faltan notas: " + String.join(", ", sinNota));
            }
            filas.add(new Fila(orden, entrada.getKey(), List.of("", matricula(entrada.getKey()), nombreCompleto(entrada.getKey()),
                    evaluados + "/" + c.cursos().size(), String.valueOf(creditosCiclo), String.valueOf(aprobados),
                    creditosCiclo == 0 ? "-" : porcentaje(aprobados, creditosCiclo),
                    credConNota == 0 ? "-" : dos(Promedios.truncar2(ptj, credConNota)), promocion, riesgo, String.join(". ", detalle))));
        }
        filas.sort(Comparator.comparingInt(Fila::orden).thenComparing(f -> nombreCompleto(f.e()), collator));
        List<List<String>> salida = new ArrayList<>();
        int n = 1;
        for (Fila f : filas) {
            List<String> celdas = new ArrayList<>(f.celdas());
            celdas.set(0, String.valueOf(n++));
            salida.add(celdas);
        }
        List<String> subtitulo = encabezado(c);
        long altos = filas.stream().filter(f -> f.orden() == 0).count();
        long incompletos = filas.stream().filter(f -> f.orden() == 1).count();
        subtitulo.add("Estudiantes: " + filas.size() + " | Riesgo alto: " + altos + " | Incompletos: " + incompletos);
        return new TablaReporte("ESTUDIANTES EN RIESGO Y PROMOCION", subtitulo, null,
                List.of("N°", "N° Matricula", "Apellidos y nombres", "Evaluados", "Cred. ciclo", "Cred. aprob.", "% aprob.",
                        "Promedio", "Promocion", "Riesgo", "Detalle"),
                List.of(3, 9, 24, 6, 5, 5, 5, 6, 9, 8, 36),
                List.of(true, false, false, true, true, true, true, true, false, false, false), salida,
                List.of("Se aprueba un curso con nota " + (int) ReglasAcademicas.NOTA_MINIMA_APROBATORIA + " o mas. "
                        + "Se promueve con el 75% o mas de los creditos del ciclo aprobados. "
                        + "ALTO = no llega al 75% ni aprobando lo que falta; INCOMPLETO = faltan notas para decidir; "
                        + "MEDIO = promueve pero con cursos desaprobados; BAJO = todo en orden. Reporte interno."), false);
    }

    // ------------------------------------------------------------------ 4. cobertura (lo que falta cargar)

    /** Resumen por ciclo de cuantas notas hay cargadas frente a las que corresponden en el periodo. */
    public TablaReporte coberturaPorCiclo(Long planId, Long periodoId) {
        PlanEstudio plan = plan(planId);
        PeriodoAcademico periodo = periodo(periodoId);
        sesionActual.requerirAutenticacion();
        Map<Long, List<RegistroAcademico>> porCiclo = registroRepository.findParaReporte(planId, periodoId).stream()
                .collect(Collectors.groupingBy(r -> r.getPlanCurso().getCiclo().getId()));

        List<List<String>> filas = new ArrayList<>();
        for (Ciclo ciclo : cicloRepository.findByPlanEstudioIdOrderByOrdenAsc(planId)) {
            int cursos = planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo.getId()).size();
            List<RegistroAcademico> regs = porCiclo.getOrDefault(ciclo.getId(), List.of());
            long estudiantes = regs.stream().map(r -> r.getTrayectoria().getId()).distinct().count();
            long esperadas = estudiantes * cursos;
            long cargadas = regs.stream().filter(r -> r.getNotaFinal() != null).count();
            long faltan = Math.max(0, esperadas - cargadas);
            String estado = regs.isEmpty() ? "Sin notas" : (faltan == 0 ? "Completo" : "Parcial");
            filas.add(List.of(TituloCiclo.de(ciclo.getNumero()), String.valueOf(cursos), String.valueOf(estudiantes),
                    String.valueOf(esperadas), String.valueOf(cargadas), String.valueOf(faltan),
                    esperadas == 0 ? "-" : porcentaje(cargadas, esperadas), estado));
        }
        return new TablaReporte("COBERTURA DE NOTAS POR CICLO", List.of("Programa: " + plan.getPrograma().getNombre(),
                "Plan: " + plan.getCodigo() + " - " + plan.getNombre(), "Periodo: " + periodo.getNombre(),
                "Emitido: " + LocalDate.now().format(FECHA)), null,
                List.of("Ciclo", "Cursos", "Estudiantes con notas", "Notas esperadas", "Notas cargadas", "Faltan", "% cobertura", "Estado"),
                List.of(14, 6, 10, 9, 9, 7, 8, 9), List.of(false, true, true, true, true, true, true, false), filas,
                List.of("Esperadas = estudiantes que ya tienen alguna nota del ciclo x cursos del ciclo. "
                        + "Un ciclo \"Sin notas\" puede ser que aun no se cargo o que nadie lo cursa en el periodo."), false);
    }

    /**
     * Detalle de lo que falta: estudiantes con notas incompletas en un ciclo (con los cursos que faltan) y, si no se
     * limita a un ciclo, los estudiantes activos del plan sin ninguna nota en el periodo.
     *
     * @param cicloId null para todos los ciclos.
     */
    public TablaReporte pendientes(Long planId, Long periodoId, Long cicloId) {
        PlanEstudio plan = plan(planId);
        PeriodoAcademico periodo = periodo(periodoId);
        sesionActual.requerirAutenticacion();
        List<RegistroAcademico> registros = registroRepository.findParaReporte(planId, periodoId);

        List<Ciclo> ciclos = cicloRepository.findByPlanEstudioIdOrderByOrdenAsc(planId).stream()
                .filter(ci -> cicloId == null || ci.getId().equals(cicloId)).toList();
        record Pendiente(int ciclo, Estudiante e, List<String> celdas) {
        }
        List<Pendiente> pendientes = new ArrayList<>();
        for (Ciclo ciclo : ciclos) {
            List<PlanCurso> cursos = planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo.getId());
            Map<Estudiante, List<RegistroAcademico>> porEstudiante = registros.stream()
                    .filter(r -> r.getPlanCurso().getCiclo().getId().equals(ciclo.getId()))
                    .collect(Collectors.groupingBy(r -> r.getTrayectoria().getEstudiante()));
            for (var entrada : porEstudiante.entrySet()) {
                Set<Long> conNota = entrada.getValue().stream().filter(r -> r.getNotaFinal() != null)
                        .map(r -> r.getPlanCurso().getId()).collect(Collectors.toSet());
                List<String> faltan = cursos.stream().filter(pc -> !conNota.contains(pc.getId()))
                        .map(pc -> pc.getCurso().getNombre()).toList();
                if (!faltan.isEmpty()) {
                    pendientes.add(new Pendiente(ciclo.getNumero(), entrada.getKey(), List.of("", matricula(entrada.getKey()),
                            nombreCompleto(entrada.getKey()), TituloCiclo.de(ciclo.getNumero()),
                            conNota.size() + "/" + cursos.size(), String.join("; ", faltan))));
                }
            }
        }
        pendientes.sort(Comparator.comparingInt(Pendiente::ciclo).thenComparing(p -> nombreCompleto(p.e()), collator));

        List<List<String>> filas = new ArrayList<>();
        int n = 1;
        for (Pendiente p : pendientes) {
            List<String> celdas = new ArrayList<>(p.celdas());
            celdas.set(0, String.valueOf(n++));
            filas.add(celdas);
        }
        long incompletos = filas.size();
        long sinNinguna = 0;
        if (cicloId == null) {
            Set<Long> conRegistros = registros.stream().map(r -> r.getTrayectoria().getId()).collect(Collectors.toSet());
            List<Trayectoria> sinNotas = trayectoriaRepository.findByPlanEstudioIdAndEstado(planId, EstadoTrayectoria.ACTIVA).stream()
                    .filter(t -> !conRegistros.contains(t.getId()))
                    .sorted(Comparator.comparing((Trayectoria t) -> nombreCompleto(t.getEstudiante()), collator)).toList();
            for (Trayectoria t : sinNotas) {
                filas.add(List.of(String.valueOf(n++), matricula(t.getEstudiante()), nombreCompleto(t.getEstudiante()), "-", "0/-",
                        "Sin ninguna nota en el periodo"));
            }
            sinNinguna = sinNotas.size();
        }
        List<String> subtitulo = new ArrayList<>(List.of("Programa: " + plan.getPrograma().getNombre(),
                "Plan: " + plan.getCodigo() + " - " + plan.getNombre(), "Periodo: " + periodo.getNombre()));
        if (cicloId != null && !ciclos.isEmpty()) {
            subtitulo.add("Ciclo: " + TituloCiclo.de(ciclos.get(0).getNumero()));
        }
        subtitulo.add("Con notas incompletas: " + incompletos + (cicloId == null ? " | Activos sin ninguna nota: " + sinNinguna : ""));
        return new TablaReporte("PENDIENTES DE CARGAR", subtitulo, null,
                List.of("N°", "N° Matricula", "Apellidos y nombres", "Ciclo", "Cursos con nota", "Cursos sin nota"),
                List.of(3, 9, 24, 12, 8, 50), List.of(true, false, false, false, true, false), filas,
                List.of("Incluye a quienes ya tienen alguna nota del ciclo pero les faltan cursos y, al ver todos los ciclos, "
                        + "a los estudiantes activos del plan sin ninguna nota en el periodo."), false);
    }

    // ------------------------------------------------------------------ 5. orden de merito

    /** Con que notas se calcula el promedio de cada estudiante en el orden de merito. */
    public enum AmbitoMerito {
        /** Las notas de un ciclo en un periodo. */
        CICLO_PERIODO,
        /** Las notas vigentes de un ciclo, de cualquier periodo (una recuperacion reemplaza a la nota anterior). */
        CICLO_VIGENTE,
        /** Las notas vigentes de todo el plan. */
        PLAN_ACUMULADO
    }

    /**
     * Orden de merito de los estudiantes con trayectoria activa en el plan que ya tienen alguna nota en el ambito.
     * Reglas: (1) entran TODOS, tambien quien tiene cursos desaprobados o notas por cargar, con una observacion que lo
     * dice; (2) quienes tienen el mismo promedio (a 2 decimales, como se imprime) comparten el puesto y no se desempata
     * por nombre (1, 2, 2, 4...); (3) tercio y quinto superior: el primer 1/3 y 1/5 de los estudiantes del orden,
     * redondeado hacia arriba e incluyendo a los empatados en el corte.
     *
     * @param cicloId        obligatorio salvo en {@link AmbitoMerito#PLAN_ACUMULADO}.
     * @param periodoId      obligatorio solo en {@link AmbitoMerito#CICLO_PERIODO}.
     * @param limitePuestos  si no es null, solo los puestos 1..limite (cuadro de honor); los empatados en el corte se incluyen.
     */
    public TablaReporte ordenMerito(Long planId, AmbitoMerito ambito, Long cicloId, Long periodoId, Integer limitePuestos) {
        sesionActual.requerirAutenticacion();
        PlanEstudio plan = plan(planId);
        Ciclo ciclo = null;
        PeriodoAcademico periodo = null;
        if (ambito != AmbitoMerito.PLAN_ACUMULADO) {
            ciclo = cicloRepository.findById(cicloId).filter(ci -> ci.getPlanEstudio().getId().equals(planId))
                    .orElseThrow(() -> new EntidadNoEncontradaException("Ciclo no encontrado en el plan: id=" + cicloId));
        }
        if (ambito == AmbitoMerito.CICLO_PERIODO) {
            periodo = periodo(periodoId);
        }
        List<PlanCurso> cursosDelCiclo = ciclo == null ? List.of() : planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo.getId());
        final Long cicloFiltro = ciclo == null ? null : ciclo.getId();

        List<RegistroAcademico> registros;
        if (ambito == AmbitoMerito.CICLO_PERIODO) {
            registros = registroRepository.findParaReporte(planId, periodo.getId()).stream()
                    .filter(r -> r.getPlanCurso().getCiclo().getId().equals(cicloFiltro)).toList();
        } else {
            // vigente = el registro mas reciente de cada curso de cada estudiante
            Map<String, RegistroAcademico> vigentes = new HashMap<>();
            for (RegistroAcademico r : registroRepository.findTodosDelPlan(planId)) {
                if (cicloFiltro != null && !r.getPlanCurso().getCiclo().getId().equals(cicloFiltro)) {
                    continue;
                }
                vigentes.merge(r.getTrayectoria().getId() + "|" + r.getPlanCurso().getId(), r,
                        (a, b) -> a.getId() > b.getId() ? a : b);
            }
            registros = List.copyOf(vigentes.values());
        }

        Set<Long> activas = trayectoriaRepository.findByPlanEstudioIdAndEstado(planId, EstadoTrayectoria.ACTIVA).stream()
                .map(Trayectoria::getId).collect(Collectors.toSet());
        Map<Estudiante, List<RegistroAcademico>> porEstudiante = registros.stream()
                .filter(r -> activas.contains(r.getTrayectoria().getId()))
                .collect(Collectors.groupingBy(r -> r.getTrayectoria().getEstudiante()));

        record Entrada(Estudiante e, double promedio, int creditos, String observacion) {
        }
        List<Entrada> entradas = new ArrayList<>();
        for (var entrada : porEstudiante.entrySet()) {
            double ptj = 0;
            int creditos = 0;
            List<String> desaprobados = new ArrayList<>();
            Set<Long> conNota = new java.util.HashSet<>();
            for (RegistroAcademico r : entrada.getValue()) {
                Double nota = r.getNotaFinal();
                if (nota == null) {
                    continue;
                }
                conNota.add(r.getPlanCurso().getId());
                if (r.getSituacion().isCuentaParaPromedio()) {
                    ptj += nota * r.getPlanCurso().getCurso().getCreditos();
                    creditos += r.getPlanCurso().getCurso().getCreditos();
                }
                if (!ReglasAcademicas.aprobada(nota)) {
                    desaprobados.add(r.getPlanCurso().getCurso().getNombre() + " (" + num(nota) + ")");
                }
            }
            if (creditos == 0) {
                continue;   // sin ninguna nota que cuente para el promedio: no entra al orden
            }
            List<String> observaciones = new ArrayList<>();
            if (!desaprobados.isEmpty()) {
                observaciones.add((desaprobados.size() == 1 ? "1 curso desaprobado: " : desaprobados.size() + " cursos desaprobados: ")
                        + String.join(", ", desaprobados));
            }
            long faltan = cursosDelCiclo.stream().filter(pc -> !conNota.contains(pc.getId())).count();
            if (faltan > 0) {
                observaciones.add("Faltan notas de " + faltan + (faltan == 1 ? " curso" : " cursos"));
            }
            entradas.add(new Entrada(entrada.getKey(), Promedios.truncar2(ptj, creditos), creditos,
                    String.join(". ", observaciones)));
        }
        entradas.sort(Comparator.comparingDouble(Entrada::promedio).reversed()
                .thenComparing(en -> nombreCompleto(en.e()), collator));

        int total = entradas.size();
        double umbralTercio = total == 0 ? 0 : entradas.get((int) Math.ceil(total / 3.0) - 1).promedio();
        double umbralQuinto = total == 0 ? 0 : entradas.get((int) Math.ceil(total / 5.0) - 1).promedio();
        long enTercio = entradas.stream().filter(en -> en.promedio() >= umbralTercio).count();
        long enQuinto = entradas.stream().filter(en -> en.promedio() >= umbralQuinto).count();

        List<List<String>> filas = new ArrayList<>();
        int puesto = 0;
        Double anterior = null;
        for (int i = 0; i < entradas.size(); i++) {
            Entrada en = entradas.get(i);
            if (anterior == null || Double.compare(en.promedio(), anterior) != 0) {
                puesto = i + 1;   // los empatados comparten el puesto; el siguiente salta (1, 2, 2, 4)
            }
            anterior = en.promedio();
            if (limitePuestos != null && puesto > limitePuestos) {
                break;
            }
            String merito = en.promedio() >= umbralQuinto ? "Quinto superior" : (en.promedio() >= umbralTercio ? "Tercio superior" : "");
            filas.add(List.of(String.valueOf(puesto), matricula(en.e()), nombreCompleto(en.e()), String.valueOf(en.creditos()),
                    dos(en.promedio()), merito, en.observacion()));
        }

        List<String> subtitulo = new ArrayList<>(List.of("Programa: " + plan.getPrograma().getNombre(),
                "Plan: " + plan.getCodigo() + " - " + plan.getNombre()));
        subtitulo.add(switch (ambito) {
            case CICLO_PERIODO -> "Ciclo: " + TituloCiclo.de(ciclo.getNumero()) + " | Periodo: " + periodo.getNombre();
            case CICLO_VIGENTE -> "Ciclo: " + TituloCiclo.de(ciclo.getNumero()) + " (notas vigentes de cualquier periodo)";
            case PLAN_ACUMULADO -> "General: promedio acumulado de todo el plan (notas vigentes)";
        });
        subtitulo.add("Emitido: " + LocalDate.now().format(FECHA));
        subtitulo.add("Estudiantes en el orden: " + total + (limitePuestos == null ? "" : " | Se muestran los primeros " + limitePuestos
                + " puestos (" + filas.size() + " estudiantes)"));
        if (total > 0) {
            subtitulo.add("Tercio superior: promedio de " + dos(umbralTercio) + " o mas (" + enTercio + " estudiantes) | "
                    + "Quinto superior: " + dos(umbralQuinto) + " o mas (" + enQuinto + ")");
        }
        return new TablaReporte("ORDEN DE MERITO", subtitulo, null,
                List.of("Puesto", "N\u00B0 Matricula", "Apellidos y nombres", "Creditos", "Promedio", "Merito", "Observacion"),
                List.of(7, 10, 26, 8, 9, 13, 36), List.of(true, false, false, true, true, false, false), filas,
                List.of("Los estudiantes con el mismo promedio (a 2 decimales) comparten el puesto; no se desempata por nombre. "
                        + "Tercio y quinto superior: el primer 1/3 y 1/5 de los estudiantes del orden, redondeado hacia arriba e "
                        + "incluyendo a los empatados en el corte. La observacion avisa de cursos desaprobados o notas por cargar; "
                        + "esos estudiantes igual entran al orden."), true);
    }

    // ------------------------------------------------------------------ 6. cuadro de honor por periodo

    /**
     * Los primeros {@code puestos} lugares de CADA especialidad en un periodo, en un solo reporte: una franja por
     * especialidad y, debajo, quienes ocupan los primeros lugares. El promedio de cada estudiante es el ponderado por
     * creditos de todas las notas del periodo (de cualquier ciclo en que haya cursado) y compiten juntos todos los ciclos
     * de la especialidad. Mismas reglas que el orden de merito: solo trayectorias activas, quien tiene cursos
     * desaprobados o notas por cargar entra igual con una observacion, y los empatados (promedio a 2 decimales)
     * comparten el lugar. Una especialidad sin notas en el periodo aparece igual, indicandolo.
     */
    public TablaReporte cuadroDeHonor(Long periodoId, int puestos) {
        sesionActual.requerirAutenticacion();
        if (puestos < 1) {
            throw new ValidacionException("El numero de lugares debe ser al menos 1.");
        }
        PeriodoAcademico periodo = periodo(periodoId);

        record Entrada(Estudiante e, double promedio, int creditos, Ciclo ciclo, String observacion) {
        }
        List<List<String>> filas = new ArrayList<>();
        Set<Integer> secciones = new java.util.HashSet<>();
        int especialidadesConNotas = 0;
        int reconocidos = 0;
        for (ProgramaEstudio programa : programaRepository.findAll().stream()
                .sorted(Comparator.comparing(ProgramaEstudio::getNombre, collator)).toList()) {
            Map<Long, List<RegistroAcademico>> porEstudiante = new LinkedHashMap<>();
            for (PlanEstudio plan : planRepository.findByProgramaId(programa.getId())) {
                Set<Long> activas = trayectoriaRepository.findByPlanEstudioIdAndEstado(plan.getId(), EstadoTrayectoria.ACTIVA)
                        .stream().map(Trayectoria::getId).collect(Collectors.toSet());
                for (RegistroAcademico r : registroRepository.findParaReporte(plan.getId(), periodoId)) {
                    if (activas.contains(r.getTrayectoria().getId())) {
                        porEstudiante.computeIfAbsent(r.getTrayectoria().getEstudiante().getId(), k -> new ArrayList<>()).add(r);
                    }
                }
            }
            List<Entrada> entradas = new ArrayList<>();
            for (List<RegistroAcademico> registros : porEstudiante.values()) {
                double ptj = 0;
                int creditos = 0;
                List<String> desaprobados = new ArrayList<>();
                Set<Long> conNota = new java.util.HashSet<>();
                Ciclo cicloActual = null;
                for (RegistroAcademico r : registros) {
                    Ciclo ciclo = r.getPlanCurso().getCiclo();
                    if (cicloActual == null || ciclo.getNumero() > cicloActual.getNumero()) {
                        cicloActual = ciclo;   // el ciclo que cursa: el mas alto con notas en el periodo
                    }
                    Double nota = r.getNotaFinal();
                    if (nota == null) {
                        continue;
                    }
                    conNota.add(r.getPlanCurso().getId());
                    if (r.getSituacion().isCuentaParaPromedio()) {
                        ptj += nota * r.getPlanCurso().getCurso().getCreditos();
                        creditos += r.getPlanCurso().getCurso().getCreditos();
                    }
                    if (!ReglasAcademicas.aprobada(nota)) {
                        desaprobados.add(r.getPlanCurso().getCurso().getNombre() + " (" + num(nota) + ")");
                    }
                }
                if (creditos == 0 || cicloActual == null) {
                    continue;
                }
                List<String> observaciones = new ArrayList<>();
                if (!desaprobados.isEmpty()) {
                    observaciones.add((desaprobados.size() == 1 ? "1 curso desaprobado: " : desaprobados.size() + " cursos desaprobados: ")
                            + String.join(", ", desaprobados));
                }
                long faltan = planCursoRepository.findByCicloIdOrderByOrdenAsc(cicloActual.getId()).stream()
                        .filter(pc -> !conNota.contains(pc.getId())).count();
                if (faltan > 0) {
                    observaciones.add("Faltan notas de " + faltan + (faltan == 1 ? " curso" : " cursos"));
                }
                entradas.add(new Entrada(registros.get(0).getTrayectoria().getEstudiante(),
                        Promedios.truncar2(ptj, creditos), creditos, cicloActual, String.join(". ", observaciones)));
            }
            entradas.sort(Comparator.comparingDouble(Entrada::promedio).reversed()
                    .thenComparing(en -> nombreCompleto(en.e()), collator));

            secciones.add(filas.size());
            filas.add(List.of("", "", programa.getNombre().toUpperCase(Locale.ROOT) + "  (" + entradas.size()
                    + (entradas.size() == 1 ? " estudiante con notas)" : " estudiantes con notas)"), "", "", "", ""));
            if (entradas.isEmpty()) {
                filas.add(List.of("", "", "Sin notas cargadas en este periodo", "", "", "", ""));
                continue;
            }
            especialidadesConNotas++;
            int puesto = 0;
            Double anterior = null;
            for (int i = 0; i < entradas.size(); i++) {
                Entrada en = entradas.get(i);
                if (anterior == null || Double.compare(en.promedio(), anterior) != 0) {
                    puesto = i + 1;   // los empatados comparten el lugar; el siguiente salta (1, 2, 2, 4)
                }
                anterior = en.promedio();
                if (puesto > puestos) {
                    break;
                }
                reconocidos++;
                filas.add(List.of(lugar(puesto), matricula(en.e()), nombreCompleto(en.e()), TituloCiclo.de(en.ciclo().getNumero()),
                        String.valueOf(en.creditos()), dos(en.promedio()), en.observacion()));
            }
        }

        List<String> subtitulo = new ArrayList<>(List.of("Periodo: " + periodo.getNombre(),
                "Emitido: " + LocalDate.now().format(FECHA),
                "Se muestran los primeros " + puestos + " lugares de cada especialidad | Especialidades con notas: "
                        + especialidadesConNotas + " | Estudiantes reconocidos: " + reconocidos));
        return new TablaReporte("CUADRO DE HONOR POR ESPECIALIDAD", subtitulo, null,
                List.of("Lugar", "N° Matricula", "Apellidos y nombres", "Ciclo", "Creditos", "Promedio", "Observacion"),
                List.of(12, 10, 30, 12, 7, 8, 34), List.of(false, false, false, false, true, true, false), filas,
                List.of("El promedio es el ponderado por creditos de las notas del periodo; en cada especialidad compiten juntos "
                        + "todos los ciclos. Los estudiantes con el mismo promedio (a 2 decimales) comparten el lugar. Solo entran "
                        + "estudiantes con trayectoria activa. La observacion avisa de cursos desaprobados o notas por cargar; "
                        + "esos estudiantes igual entran al orden."), true, secciones);
    }

    private static String lugar(int puesto) {
        return switch (puesto) {
            case 1 -> "Primer lugar";
            case 2 -> "Segundo lugar";
            case 3 -> "Tercer lugar";
            default -> puesto + "° lugar";
        };
    }

    // ------------------------------------------------------------------ 7. historial de cursos desaprobados

    /**
     * El periodo mas reciente (por anio y semestre: I, II y luego el extraordinario) que tiene alguna nota cargada; es
     * el que propone la pantalla en el historial de desaprobados.
     */
    public Optional<PeriodoAcademico> ultimoPeriodoConNotas() {
        sesionActual.requerirAutenticacion();
        return periodoRepository.findAllById(registroRepository.findIdsDePeriodosConNotas()).stream()
                .max(Comparator.comparingInt(ReporteService::ordenPeriodo));
    }

    /**
     * De los estudiantes que cursan un ciclo en un periodo (tienen registros de ese ciclo en el periodo), el historial de
     * cursos desaprobados (nota menor a 11) en periodos ANTERIORES, de cualquier ciclo del plan. Va agrupado por
     * especialidad (plan de estudio) y para cada curso dice si sigue pendiente o ya se recupero: un curso esta pendiente
     * cuando su nota mas reciente, hasta el periodo elegido inclusive, sigue desaprobada.
     *
     * @param numeroCiclo numero del ciclo (1-10); es el mismo numero en todas las especialidades.
     */
    public TablaReporte historialDesaprobados(Long periodoId, int numeroCiclo) {
        sesionActual.requerirAutenticacion();
        PeriodoAcademico periodo = periodo(periodoId);
        int ordenElegido = ordenPeriodo(periodo);

        record Entrada(Estudiante e, int enPeriodo, int anteriores, int pendientes, String detalle) {
            int grupo() {
                return pendientes > 0 ? 0 : anteriores > 0 ? 1 : 2;
            }
        }
        List<PlanEstudio> planes = planRepository.findAll().stream()
                .sorted(Comparator.comparing((PlanEstudio p) -> p.getPrograma().getNombre(), collator)
                        .thenComparing(PlanEstudio::getCodigo))
                .toList();

        List<List<String>> filas = new ArrayList<>();
        Set<Integer> secciones = new java.util.HashSet<>();
        int totalEstudiantes = 0;
        int totalConPendientes = 0;
        int especialidades = 0;
        int excluidosPorSubsanacion = 0;
        for (PlanEstudio plan : planes) {
            Map<Long, List<RegistroAcademico>> porEstudiante = registroRepository.findHistorialDelPlan(plan.getId()).stream()
                    .collect(Collectors.groupingBy(r -> r.getTrayectoria().getEstudiante().getId()));
            List<Entrada> entradas = new ArrayList<>();
            for (List<RegistroAcademico> registros : porEstudiante.values()) {
                boolean cursando = cursaElCiclo(registros, periodoId, numeroCiclo);
                if (!cursando) {
                    if (esperaSubsanacion(registros, periodoId, numeroCiclo)) {
                        excluidosPorSubsanacion++;
                    }
                    continue;
                }
                int enPeriodo = (int) registros.stream()
                        .filter(r -> r.getPeriodo().getId().equals(periodoId)
                                && r.getPlanCurso().getCiclo().getNumero() == numeroCiclo
                                && r.getNotaFinal() != null && !ReglasAcademicas.aprobada(r.getNotaFinal()))
                        .count();

                Map<Long, List<RegistroAcademico>> porCurso = registros.stream()
                        .filter(r -> r.getNotaFinal() != null && ordenPeriodo(r.getPeriodo()) <= ordenElegido)
                        .collect(Collectors.groupingBy(r -> r.getPlanCurso().getId()));
                record CursoDesaprobado(int ciclo, String texto, boolean pendiente) {
                }
                List<CursoDesaprobado> desaprobados = new ArrayList<>();
                for (List<RegistroAcademico> intentos : porCurso.values()) {
                    intentos.sort(Comparator.comparingInt((RegistroAcademico r) -> ordenPeriodo(r.getPeriodo()))
                            .thenComparing(RegistroAcademico::getId));
                    List<RegistroAcademico> fallidos = intentos.stream()
                            .filter(r -> ordenPeriodo(r.getPeriodo()) < ordenElegido && !ReglasAcademicas.aprobada(r.getNotaFinal()))
                            .toList();
                    if (fallidos.isEmpty()) {
                        continue;
                    }
                    RegistroAcademico ultimo = intentos.get(intentos.size() - 1);
                    boolean pendiente = !ReglasAcademicas.aprobada(ultimo.getNotaFinal());
                    String intentosFallidos = fallidos.stream()
                            .map(r -> num(r.getNotaFinal()) + " (" + r.getPeriodo().getNombre() + ")")
                            .collect(Collectors.joining(", "));
                    String estado = pendiente
                            ? (ultimo.getPeriodo().getId().equals(periodoId) ? "PENDIENTE (de nuevo " + num(ultimo.getNotaFinal()) + " en este periodo)"
                                    : "PENDIENTE")
                            : "recuperado con " + num(ultimo.getNotaFinal()) + " (" + ultimo.getPeriodo().getNombre() + ")";
                    PlanCurso pc = fallidos.get(0).getPlanCurso();
                    desaprobados.add(new CursoDesaprobado(pc.getCiclo().getNumero(),
                            TituloCiclo.de(pc.getCiclo().getNumero()) + " - " + pc.getCurso().getNombre() + ": " + intentosFallidos
                                    + " -> " + estado, pendiente));
                }
                desaprobados.sort(Comparator.comparingInt(CursoDesaprobado::ciclo).thenComparing(CursoDesaprobado::texto));
                entradas.add(new Entrada(registros.get(0).getTrayectoria().getEstudiante(), enPeriodo, desaprobados.size(),
                        (int) desaprobados.stream().filter(CursoDesaprobado::pendiente).count(),
                        desaprobados.stream().map(CursoDesaprobado::texto).collect(Collectors.joining(" | "))));
            }
            if (entradas.isEmpty()) {
                continue;
            }
            entradas.sort(Comparator.comparingInt(Entrada::grupo).thenComparing(Comparator.comparingInt(Entrada::pendientes).reversed())
                    .thenComparing(en -> nombreCompleto(en.e()), collator));
            long conPendientes = entradas.stream().filter(en -> en.pendientes() > 0).count();
            especialidades++;
            totalEstudiantes += entradas.size();
            totalConPendientes += (int) conPendientes;

            secciones.add(filas.size());
            filas.add(List.of("", "", plan.getPrograma().getNombre().toUpperCase(Locale.ROOT) + "  (plan " + plan.getCodigo() + ")  -  "
                    + entradas.size() + (entradas.size() == 1 ? " estudiante" : " estudiantes") + ", " + conPendientes
                    + " con cursos pendientes", "", "", "", "", ""));
            int n = 1;
            for (Entrada en : entradas) {
                String situacion = en.pendientes() > 0 ? "CON PENDIENTES" : en.anteriores() > 0 ? "RECUPERADOS" : "SIN DESAPROBADOS";
                filas.add(List.of(String.valueOf(n++), matricula(en.e()), nombreCompleto(en.e()), String.valueOf(en.enPeriodo()),
                        String.valueOf(en.anteriores()), String.valueOf(en.pendientes()), situacion, en.detalle()));
            }
        }
        List<String> subtitulo = new ArrayList<>(List.of("Periodo: " + periodo.getNombre(), "Ciclo: " + TituloCiclo.de(numeroCiclo),
                "Emitido: " + LocalDate.now().format(FECHA),
                "Estudiantes: " + totalEstudiantes + " | Con cursos desaprobados pendientes: " + totalConPendientes
                        + " | Especialidades: " + especialidades));
        if (excluidosPorSubsanacion > 0) {
            subtitulo.add("No se consideran " + excluidosPorSubsanacion + " estudiante(s) marcados PARA SUBSANACION o ESTUDIANTE DE X CICLO "
                    + "(no son de este ciclo), hasta que se actualice su situacion (RD, acta de subsanacion o nota modificada).");
        }
        return new TablaReporte("HISTORIAL DE CURSOS DESAPROBADOS", subtitulo, null,
                List.of("N°", "N° Matricula", "Apellidos y nombres", "Desaprob. en el periodo", "Desaprob. anteriores",
                        "Aun pendientes", "Situacion", "Cursos desaprobados en periodos anteriores"),
                List.of(3, 9, 26, 7, 7, 7, 12, 70), List.of(true, false, false, true, true, true, false, false), filas,
                List.of("Estudiantes que cursan el ciclo en el periodo, por especialidad. Se desaprueba con nota menor a "
                        + (int) ReglasAcademicas.NOTA_MINIMA_APROBATORIA + ". \"Desaprob. anteriores\" cuenta cursos (de cualquier ciclo "
                        + "del plan) con alguna nota desaprobatoria en periodos anteriores al elegido; \"Aun pendientes\" son los que su "
                        + "nota mas reciente, hasta este periodo, sigue desaprobada. Una nota 0 cuenta como desaprobada. El Excel trae ademas las fichas "
                        + "(un curso por fila con su nota) de cada estudiante. Reporte interno."),
                false, secciones, true);
    }

    /**
     * Las trayectorias de los estudiantes del historial (los que cursan el ciclo en el periodo), por especialidad y en
     * orden alfabetico: son las fichas que el reporte puede generar todas juntas.
     *
     * @param matriculas si no es null ni vacio, solo los estudiantes con ese DNI o codigo (los que se marcaron en la tabla).
     */
    public List<Long> trayectoriasDelHistorial(Long periodoId, int numeroCiclo, Set<String> matriculas) {
        sesionActual.requerirAutenticacion();
        periodo(periodoId);
        List<PlanEstudio> planes = planRepository.findAll().stream()
                .sorted(Comparator.comparing((PlanEstudio p) -> p.getPrograma().getNombre(), collator)
                        .thenComparing(PlanEstudio::getCodigo))
                .toList();
        List<Long> ids = new ArrayList<>();
        for (PlanEstudio plan : planes) {
            Map<Long, Trayectoria> porEstudiante = new HashMap<>();
            for (RegistroAcademico r : registroRepository.findHistorialDelPlan(plan.getId())) {
                if (r.getPeriodo().getId().equals(periodoId) && r.getPlanCurso().getCiclo().getNumero() == numeroCiclo
                        && !esParaSubsanacion(r)) {
                    Estudiante e = r.getTrayectoria().getEstudiante();
                    if (matriculas == null || matriculas.isEmpty() || matriculas.contains(matricula(e))) {
                        porEstudiante.putIfAbsent(e.getId(), r.getTrayectoria());
                    }
                }
            }
            porEstudiante.values().stream()
                    .sorted(Comparator.comparing((Trayectoria t) -> nombreCompleto(t.getEstudiante()), collator))
                    .forEach(t -> ids.add(t.getId()));
        }
        return ids;
    }

    /**
     * Las fichas (todos los ciclos del plan con todos sus cursos y la nota vigente de cada uno) de los estudiantes que
     * cursan el ciclo en el periodo, agrupadas por especialidad. La nota vigente es la mas reciente hasta el periodo
     * elegido; la observacion dice si el curso sigue PENDIENTE (la nota vigente esta desaprobada) o fue SUBSANADO (se
     * desaprobo antes y luego se aprobo). Si la nota tiene una observacion escrita (p. ej. "SUBSANADO 2023-II" o el numero de
     * la resolucion), se muestra esa.
     *
     * @param matriculas si no es null ni vacio, solo los estudiantes con ese DNI o codigo (los marcados en la tabla).
     */
    public List<FichaGrupo> fichasDelGrupo(Long periodoId, int numeroCiclo, Set<String> matriculas) {
        sesionActual.requerirAutenticacion();
        int ordenElegido = ordenPeriodo(periodo(periodoId));
        List<PlanEstudio> planes = planRepository.findAll().stream()
                .sorted(Comparator.comparing((PlanEstudio p) -> p.getPrograma().getNombre(), collator)
                        .thenComparing(PlanEstudio::getCodigo))
                .toList();
        List<FichaGrupo> salida = new ArrayList<>();
        for (PlanEstudio plan : planes) {
            Map<Long, List<RegistroAcademico>> porEstudiante = registroRepository.findHistorialDelPlan(plan.getId()).stream()
                    .collect(Collectors.groupingBy(r -> r.getTrayectoria().getEstudiante().getId()));
            // los cursos de cada ciclo del plan, en el orden del plan
            List<Ciclo> ciclos = cicloRepository.findByPlanEstudioIdOrderByOrdenAsc(plan.getId());
            Map<Long, List<PlanCurso>> cursosDelCiclo = new HashMap<>();
            for (Ciclo ciclo : ciclos) {
                cursosDelCiclo.put(ciclo.getId(), planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo.getId()));
            }
            List<FichaGrupo.Estudiante> estudiantes = new ArrayList<>();
            List<Map.Entry<Estudiante, List<RegistroAcademico>>> elegidos = new ArrayList<>();
            for (List<RegistroAcademico> registros : porEstudiante.values()) {
                Estudiante e = registros.get(0).getTrayectoria().getEstudiante();
                boolean cursando = cursaElCiclo(registros, periodoId, numeroCiclo);
                if (cursando && (matriculas == null || matriculas.isEmpty() || matriculas.contains(matricula(e)))) {
                    elegidos.add(Map.entry(e, registros));
                }
            }
            elegidos.sort(Comparator.comparing((Map.Entry<Estudiante, List<RegistroAcademico>> en) -> nombreCompleto(en.getKey()), collator));
            for (var elegido : elegidos) {
                Map<Long, List<RegistroAcademico>> porCurso = elegido.getValue().stream()
                        .filter(r -> r.getNotaFinal() != null && ordenPeriodo(r.getPeriodo()) <= ordenElegido)
                        .collect(Collectors.groupingBy(r -> r.getPlanCurso().getId()));
                porCurso.values().forEach(intentos -> intentos.sort(
                        Comparator.comparingInt((RegistroAcademico r) -> ordenPeriodo(r.getPeriodo())).thenComparing(RegistroAcademico::getId)));
                // el primer ciclo con notas: los cursos de ciclos anteriores sin nota son de traslado, no pendientes
                // (las convalidadas por traslado no cuentan: los cursos sin convalidar de esos ciclos siguen siendo de traslado)
                int cicloInicio = porCurso.values().stream().flatMap(List::stream)
                        .filter(r -> !"CONVALIDADO".equals(r.getSituacion().getCodigo()))
                        .mapToInt(r -> r.getPlanCurso().getCiclo().getNumero()).min().orElse(1);
                // interno: tiene notas en otra trayectoria de este instituto (cambio de especialidad); externo: viene de otro pedagogico
                String tipoTraslado = "";
                if (cicloInicio > 1) {
                    boolean interno = trayectoriaRepository.findByEstudianteIdOrderByFechaInicioDesc(elegido.getKey().getId()).stream()
                            .anyMatch(t -> !t.getPlanEstudio().getId().equals(plan.getId()) && registroRepository.existsByTrayectoriaId(t.getId()));
                    tipoTraslado = interno ? "INTERNO" : "EXTERNO";
                }
                final String etiquetaTraslado = tipoTraslado.isEmpty() ? "" : "TRASLADO " + tipoTraslado;
                List<FichaGrupo.Ciclo> fichaCiclos = new ArrayList<>();
                for (Ciclo ciclo : ciclos) {
                    List<FichaGrupo.Curso> cursos = new ArrayList<>();
                    for (PlanCurso pc : cursosDelCiclo.get(ciclo.getId())) {
                        List<RegistroAcademico> intentos = porCurso.get(pc.getId());
                        if (intentos == null) {
                            boolean traslado = ciclo.getNumero() < cicloInicio;
                            cursos.add(new FichaGrupo.Curso(pc.getCurso().getNombre(), null, traslado ? etiquetaTraslado : "", "", false, traslado));
                            continue;
                        }
                        RegistroAcademico vigente = intentos.get(intentos.size() - 1);
                        List<RegistroAcademico> anteriores = intentos.subList(0, intentos.size() - 1);
                        String detalleAnteriores = anteriores.stream()
                                .filter(r -> !ReglasAcademicas.aprobada(r.getNotaFinal()))
                                .map(r -> num(r.getNotaFinal()) + " (" + r.getPeriodo().getNombre() + ")")
                                .collect(Collectors.joining(", "));
                        String observacion;
                        if (!ReglasAcademicas.aprobada(vigente.getNotaFinal())) {
                            observacion = detalleAnteriores.isEmpty() ? "PENDIENTE"
                                    : "PENDIENTE (desaprobado antes: " + detalleAnteriores + ")";
                        } else if (!detalleAnteriores.isEmpty()) {
                            observacion = "SUBSANADO: " + detalleAnteriores + " -> " + num(vigente.getNotaFinal())
                                    + " (" + vigente.getPeriodo().getNombre() + ")";
                        } else {
                            observacion = "";
                        }
                        // lo que se escribio en la observacion de la nota (p. ej. "SUBSANADO 2023-II" o el numero de RD) manda sobre lo calculado
                        String guardada = vigente.getObservacion();
                        if (guardada != null && !guardada.isBlank()) {
                            observacion = guardada.strip() + (ReglasAcademicas.aprobada(vigente.getNotaFinal()) ? "" : " - PENDIENTE");
                        }
                        boolean subsanado = ReglasAcademicas.aprobada(vigente.getNotaFinal()) && (!detalleAnteriores.isEmpty()
                                || (guardada != null && esObservacionSubsanado(guardada)));
                        cursos.add(new FichaGrupo.Curso(pc.getCurso().getNombre(), vigente.getNotaFinal(), observacion,
                                vigente.getPeriodo().getNombre(), subsanado, false));
                    }
                    fichaCiclos.add(new FichaGrupo.Ciclo(ciclo.getNumero(), TituloCiclo.de(ciclo.getNumero()), cursos));
                }
                Estudiante e = elegido.getKey();
                estudiantes.add(new FichaGrupo.Estudiante(nombreCompleto(e), nz(e.getDni()), nz(e.getCodigo()), cicloInicio, tipoTraslado, fichaCiclos));
            }
            if (!estudiantes.isEmpty()) {
                salida.add(new FichaGrupo(plan.getPrograma().getNombre(), plan.getNombre(), estudiantes));
            }
        }
        return salida;
    }

    /** "S-2023-II" (formato actual) o "SUBSANADO ..." (formato anterior) en la observacion de la nota. */
    static boolean esObservacionSubsanado(String observacion) {
        String o = observacion.strip().toUpperCase(Locale.ROOT);
        return o.startsWith("SUBSANADO") || o.matches("S-\\d{4}-.*");
    }

    /**
     * Hoja "check list": por cada estudiante de las fichas, si tiene pendientes (SI / NO), cuantos y de que tipo, y solo los
     * periodos (no el texto largo de la observacion). Pendiente = curso de los ciclos I a {@code numeroCiclo} sin nota (no
     * tiene nota) o con la nota vigente desaprobada (por subsanacion).
     */
    public TablaReporte checklistDePendientes(List<FichaGrupo> fichas, String nombrePeriodo, int numeroCiclo) {
        sesionActual.requerirAutenticacion();
        List<List<String>> filas = new ArrayList<>();
        Set<Integer> secciones = new java.util.HashSet<>();
        int totalEstudiantes = 0;
        int totalConPendientes = 0;
        for (FichaGrupo grupo : fichas) {
            List<List<String>> deLaEspecialidad = new ArrayList<>();
            int n = 1;
            int conPendientes = 0;
            for (FichaGrupo.Estudiante e : grupo.estudiantes()) {
                int desaprobados = 0;
                int sinNota = 0;
                int porTraslado = 0;
                Set<String> periodosSubsanacion = new java.util.LinkedHashSet<>();
                Set<String> periodosPendientes = new java.util.LinkedHashSet<>();
                for (FichaGrupo.Ciclo ciclo : e.ciclos()) {
                    if (ciclo.numero() > numeroCiclo) {
                        continue;
                    }
                    for (FichaGrupo.Curso curso : ciclo.cursos()) {
                        if (curso.nota() == null) {
                            if (curso.traslado()) {
                                porTraslado++;
                            } else {
                                sinNota++;
                            }
                        } else if (!ReglasAcademicas.aprobada(curso.nota())) {
                            desaprobados++;
                            periodosPendientes.add(curso.periodo());
                        } else if (curso.subsanado()) {
                            periodosSubsanacion.add(curso.periodo());
                        }
                    }
                }
                int pendientes = desaprobados + sinNota;
                if (pendientes > 0) {
                    conPendientes++;
                }
                deLaEspecialidad.add(List.of(String.valueOf(n++), e.dni().isBlank() ? e.codigo() : e.dni(), e.nombre(),
                        pendientes > 0 ? "X" : "", pendientes == 0 ? "X" : "", String.valueOf(pendientes),
                        String.valueOf(desaprobados), String.valueOf(sinNota), String.join(", ", periodosSubsanacion),
                        String.join(", ", periodosPendientes), e.tipoTraslado(), String.valueOf(e.cicloInicio()), String.valueOf(porTraslado)));
            }
            totalEstudiantes += grupo.estudiantes().size();
            totalConPendientes += conPendientes;
            secciones.add(filas.size());
            filas.add(List.of("", "", grupo.especialidad().toUpperCase(Locale.ROOT) + "  -  " + grupo.estudiantes().size()
                    + (grupo.estudiantes().size() == 1 ? " estudiante" : " estudiantes") + ", " + conPendientes + " con pendientes",
                    "", "", "", "", "", "", "", "", "", ""));
            filas.addAll(deLaEspecialidad);
        }
        List<String> subtitulo = List.of("Periodo: " + nombrePeriodo, "Ciclo: " + TituloCiclo.de(numeroCiclo),
                "Emitido: " + LocalDate.now().format(FECHA),
                "Estudiantes: " + totalEstudiantes + " | Con pendientes: " + totalConPendientes + " | Sin pendientes: "
                        + (totalEstudiantes - totalConPendientes));
        return new TablaReporte("CHECK LIST DE PENDIENTES", subtitulo,
                List.of(new Grupo("", 3), new Grupo("\u00bfTIENE PENDIENTES?", 2), new Grupo("N\u00b0 DE PENDIENTES", 3), new Grupo("PERIODO", 2),
                        new Grupo("TRASLADO", 3)),
                List.of("N°", "DNI", "Apellidos y nombres", "SI", "NO", "Total", "Por subsanacion (desaprobados)", "Sin nota",
                        "De la subsanacion", "De los pendientes", "Tipo de traslado", "Desde el ciclo", "Cursos que no cuentan"),
                List.of(4, 10, 30, 5, 5, 7, 12, 8, 16, 20, 11, 8, 10),
                List.of(true, false, false, false, false, true, true, true, false, false, false, true, true), filas,
                List.of("Pendiente = curso de los ciclos 1 al " + numeroCiclo
                        + " sin nota o con la nota vigente menor a " + (int) ReglasAcademicas.NOTA_MINIMA_APROBATORIA
                        + ". \"Por subsanacion\" son los desaprobados; \"Sin nota\" son los cursos sin calificacion. "
                        + "Periodo de la subsanacion = periodo en que se subsanaron cursos; periodo de los pendientes = periodo de las notas desaprobadas. "
                        + "Traslado: si el estudiante no tiene notas en los primeros ciclos y si en los ultimos, se entiende que se traslado: su primer ciclo "
                        + "con notas es \"Desde el ciclo\" y los cursos anteriores no cuentan como pendientes. EXTERNO = viene de otro pedagogico; "
                        + "INTERNO = cursó antes en otra especialidad de este instituto."),
                false, secciones, false);
    }

    /**
     * True si la nota lleva la observacion "PARA SUBSANACION" (como en las actas: el estudiante aun no esta promovido en ese
     * ciclo) o "ESTUDIANTE DE X CICLO" (cursos de un ciclo anterior rendidos por un estudiante que ya es de otro ciclo): en
     * los dos casos el estudiante no se cuenta como estudiante de ese ciclo.
     */
    private static boolean esParaSubsanacion(RegistroAcademico r) {
        String o = r.getObservacion();
        if (o == null) {
            return false;
        }
        String n = java.text.Normalizer.normalize(o, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT).strip();
        return n.startsWith("PARA SUBSANACION") || n.startsWith("ESTUDIANTE DE X CICLO");
    }

    /** Las notas del estudiante en ese ciclo y periodo (las convalidadas por traslado no son cursadas en este plan). */
    private static List<RegistroAcademico> delCiclo(List<RegistroAcademico> registros, Long periodoId, int numeroCiclo) {
        return registros.stream().filter(r -> r.getPeriodo().getId().equals(periodoId)
                && r.getPlanCurso().getCiclo().getNumero() == numeroCiclo
                && !"CONVALIDADO".equals(r.getSituacion().getCodigo())).toList();
    }

    /** Cursa el ciclo en el periodo si tiene notas ahi y no todas dicen PARA SUBSANACION. */
    private static boolean cursaElCiclo(List<RegistroAcademico> registros, Long periodoId, int numeroCiclo) {
        List<RegistroAcademico> notas = delCiclo(registros, periodoId, numeroCiclo);
        return !notas.isEmpty() && !notas.stream().allMatch(ReporteService::esParaSubsanacion);
    }

    /** Tiene notas en el ciclo y periodo, pero todas dicen PARA SUBSANACION. */
    private static boolean esperaSubsanacion(List<RegistroAcademico> registros, Long periodoId, int numeroCiclo) {
        List<RegistroAcademico> notas = delCiclo(registros, periodoId, numeroCiclo);
        return !notas.isEmpty() && notas.stream().allMatch(ReporteService::esParaSubsanacion);
    }

    /** Orden cronologico de un periodo: por anio y, dentro del anio, I, II y despues los demas (extraordinarios). */
    private static int ordenPeriodo(PeriodoAcademico p) {
        return pe.edu.sigfa.periodo.service.OrdenPeriodo.de(p);
    }

    // ------------------------------------------------------------------ apoyo

    private record Contexto(PlanEstudio plan, Ciclo ciclo, PeriodoAcademico periodo, List<PlanCurso> cursos,
                            List<RegistroAcademico> registros) {
    }

    private Contexto contexto(Long planId, Long cicloId, Long periodoId) {
        sesionActual.requerirAutenticacion();
        PlanEstudio plan = plan(planId);
        Ciclo ciclo = cicloRepository.findById(cicloId)
                .filter(ci -> ci.getPlanEstudio().getId().equals(planId))
                .orElseThrow(() -> new EntidadNoEncontradaException("Ciclo no encontrado en el plan: id=" + cicloId));
        PeriodoAcademico periodo = periodo(periodoId);
        List<PlanCurso> cursos = planCursoRepository.findByCicloIdOrderByOrdenAsc(cicloId);
        List<RegistroAcademico> registros = registroRepository.findParaReporte(planId, periodoId).stream()
                .filter(r -> r.getPlanCurso().getCiclo().getId().equals(cicloId)).toList();
        return new Contexto(plan, ciclo, periodo, cursos, registros);
    }

    private PlanEstudio plan(Long planId) {
        return planRepository.findById(planId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Plan de estudio no encontrado: id=" + planId));
    }

    private PeriodoAcademico periodo(Long periodoId) {
        return periodoRepository.findById(periodoId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Periodo no encontrado: id=" + periodoId));
    }

    private List<String> encabezado(Contexto c) {
        return new ArrayList<>(List.of("Programa: " + c.plan().getPrograma().getNombre(),
                "Plan: " + c.plan().getCodigo() + " - " + c.plan().getNombre(),
                "Ciclo: " + TituloCiclo.de(c.ciclo().getNumero()), "Periodo: " + c.periodo().getNombre(),
                "Emitido: " + LocalDate.now().format(FECHA)));
    }

    private Map<Estudiante, Map<Long, RegistroAcademico>> notasPorEstudiante(Contexto c) {
        Map<Estudiante, Map<Long, RegistroAcademico>> mapa = new HashMap<>();
        for (RegistroAcademico r : c.registros()) {
            mapa.computeIfAbsent(r.getTrayectoria().getEstudiante(), k -> new HashMap<>()).put(r.getPlanCurso().getId(), r);
        }
        return mapa;
    }

    private List<Map.Entry<Estudiante, Map<Long, RegistroAcademico>>> estudiantesOrdenados(
            Map<Estudiante, Map<Long, RegistroAcademico>> mapa) {
        return mapa.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<Estudiante, Map<Long, RegistroAcademico>> e) -> nombreCompleto(e.getKey()), collator))
                .toList();
    }

    private static String nombreCompleto(Estudiante e) {
        return nz(e.getApellidoPaterno()) + (e.getApellidoMaterno() == null || e.getApellidoMaterno().isBlank() ? ""
                : " " + e.getApellidoMaterno()) + ", " + nz(e.getNombres());
    }

    private static String matricula(Estudiante e) {
        return e.getDni() != null && !e.getDni().isBlank() ? e.getDni() : nz(e.getCodigo());
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /** La letra con que el acta rotula la situacion (las mismas que reconoce el OCR de actas). */
    static String letra(String codigo, String nombre) {
        return switch (codigo) {
            case EscalaLiteral.DESTACADO -> "D";
            case EscalaLiteral.LOGRADO -> "L";
            case EscalaLiteral.PROCESO -> "E";
            case EscalaLiteral.INICIO -> "I";
            case EscalaLiteral.PREVIO_INICIO -> "P";
            case "RETIRADO" -> "T";
            default -> nombre == null || nombre.isBlank() ? "" : nombre.substring(0, 1).toUpperCase(Locale.ROOT);
        };
    }

    private static String num(double v) {
        return Math.rint(v) == v ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    private static String dos(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static String porcentaje(double parte, double total) {
        return String.format(Locale.ROOT, "%.0f%%", 100.0 * parte / total);
    }
}
