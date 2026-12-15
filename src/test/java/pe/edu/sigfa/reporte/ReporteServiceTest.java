package pe.edu.sigfa.reporte;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.nota.repository.SituacionAcademicaRepository;
import pe.edu.sigfa.nota.service.EscalaLiteral;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.repository.PlanCursoRepository;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.CursoService;
import pe.edu.sigfa.programa.service.PlanCursoService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.reporte.service.ReporteService;
import pe.edu.sigfa.reporte.service.TablaReporte;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

/**
 * Cada regla de los reportes con un escenario pequeno (4 cursos de 4 creditos = 16; el 75% son 12 creditos).
 * Estudiantes: Alva (todo aprobado), Benites (aprueba 12 y desaprueba 1), Calla (no llega), Davila (solo 2 notas),
 * Espinoza (3 notas aprobadas, le falta 1) y Ferro (activo, sin ninguna nota).
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReporteServiceTest {

    @BeforeAll
    static void baseAislada() throws IOException {
        System.setProperty("sigfa.home-dir", Files.createTempDirectory("sigfa-reporte-test-home-").toString());
    }

    @Autowired
    private ReporteService reporteService;
    @Autowired
    private pe.edu.sigfa.reporte.service.ExportadorPdf exportadorPdf;
    @Autowired
    private pe.edu.sigfa.reporte.service.ExportadorExcel exportadorExcel;
    @Autowired
    private InstitucionService institucionService;
    @Autowired
    private ProgramaEstudioService programaEstudioService;
    @Autowired
    private PlanEstudioService planEstudioService;
    @Autowired
    private CicloService cicloService;
    @Autowired
    private CursoService cursoService;
    @Autowired
    private PlanCursoService planCursoService;
    @Autowired
    private PlanCursoRepository planCursoRepository;
    @Autowired
    private PeriodoAcademicoService periodoAcademicoService;
    @Autowired
    private EstudianteService estudianteService;
    @Autowired
    private TrayectoriaService trayectoriaService;
    @Autowired
    private RegistroAcademicoService registroAcademicoService;
    @Autowired
    private SituacionAcademicaRepository situacionRepository;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    private static AdminBootstrapResult.Credenciales credenciales;
    private static boolean armado;
    private static PlanEstudio plan;
    private static Ciclo ciclo1;
    private static PeriodoAcademico periodo;
    private static PeriodoAcademico periodo2;

    @BeforeEach
    void preparar() {
        if (credenciales == null) {
            credenciales = adminBootstrapResult.consumir().orElseThrow();
        }
        authService.cerrarSesion();
        authService.autenticar(credenciales.username(), credenciales.password());
        if (armado) {
            return;
        }
        institucionService.guardar("IESPP Juliaca", "JULI", null, null, null);
        ProgramaEstudio programa = programaEstudioService.crear("RPT", "Educacion Reportes", null, 10);
        plan = planEstudioService.crear(programa.getId(), "PR-1", "Plan de reportes", null, null);
        ciclo1 = cicloService.crear(plan.getId(), 1, "Ciclo I", 1);
        cicloService.crear(plan.getId(), 2, "Ciclo II", 2);
        int orden = 1;
        for (String nombre : List.of("ARTE", "BIOLOGIA", "CALCULO", "DIDACTICA")) {
            var curso = cursoService.crear("RPT-" + orden, nombre, 4, null, null);
            planCursoService.asignar(plan.getId(), ciclo1.getId(), curso.getId(), orden++, true);
        }
        periodo = periodoAcademicoService.crear("2040-I", 2040, null, null, null);

        // notas por estudiante en el orden ARTE, BIOLOGIA, CALCULO, DIDACTICA (null = sin nota)
        periodo2 = periodoAcademicoService.crear("2040-II", 2040, null, null, null);
        Trayectoria trayectoriaAlva = estudiante("80000001", "ALVA", "PEREZ", "Ana", 15.0, 16.0, 17.0, 19.0);
        // Alva recupera ARTE en el segundo periodo con 20: la nota vigente pasa de 15 a 20
        registroAcademicoService.guardarMasivo(trayectoriaAlva.getId(), periodo2.getId(), List.of(new ItemNota(
                planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo1.getId()).get(0).getId(), 20.0,
                situacionRepository.findByCodigo(EscalaLiteral.DESTACADO).orElseThrow().getId(), null)));
        estudiante("80000002", "BENITES", "RAMOS", "Beto", 15.0, 15.0, 15.0, 8.0);
        estudiante("80000003", "CALLA", "SOTO", "Carla", 8.0, 9.0, 15.0, 15.0);
        estudiante("80000004", "DAVILA", "VEGA", "Dino", 15.0, 15.0, null, null);
        estudiante("80000005", "ESPINOZA", "LUNA", "Elsa", 15.0, 15.0, 15.0, null);
        trayectoriaService.iniciar(estudianteService.crear("80000006", "80000006", "Fabio", "FERRO", "DIAZ", null, null,
                null, null, null).getId(), programa.getId(), plan.getId(), null, "prueba");
        armado = true;
    }

    private Trayectoria estudiante(String dni, String paterno, String materno, String nombres, Double... notas) {
        var e = estudianteService.crear(dni, dni, nombres, paterno, materno, null, null, null, null, null);
        Trayectoria t = trayectoriaService.iniciar(e.getId(), plan.getPrograma().getId(), plan.getId(), null, "prueba");
        List<PlanCurso> cursos = planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo1.getId());
        List<ItemNota> items = new java.util.ArrayList<>();
        for (int i = 0; i < notas.length; i++) {
            if (notas[i] != null) {
                Long situacionId = situacionRepository.findByCodigo(EscalaLiteral.codigoPara(notas[i])).orElseThrow().getId();
                items.add(new ItemNota(cursos.get(i).getId(), notas[i], situacionId, null));
            }
        }
        registroAcademicoService.guardarMasivo(t.getId(), periodo.getId(), items);
        return t;
    }

    private static List<String> fila(TablaReporte t, String contiene) {
        return t.filas().stream().filter(f -> f.stream().anyMatch(c -> c.contains(contiene))).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------------ acta consolidada

    @Test
    void actaConsolidada_tieneUnGrupoPorCursoYLaNominaOrdenadaPorApellido() {
        TablaReporte acta = reporteService.actaConsolidada(plan.getId(), ciclo1.getId(), periodo.getId());

        assertThat(acta.titulo()).isEqualTo("ACTA CONSOLIDADA DE NOTAS");
        assertThat(acta.firmas()).isTrue();
        // 5 de identificacion + 4 cursos x (Sit., Nota, PTJ) + 3 de total
        assertThat(acta.columnas()).hasSize(5 + 4 * 3 + 3);
        assertThat(acta.grupos().stream().mapToInt(g -> g.columnas()).sum()).isEqualTo(acta.columnas().size());
        assertThat(acta.grupos()).extracting(g -> g.texto()).contains("ARTE (4 cred.)", "DIDACTICA (4 cred.)", "TOTAL");
        assertThat(acta.columnas().subList(0, 5)).containsExactly("N°", "N° Matricula", "Apellido paterno",
                "Apellido materno", "Nombres");
        // Ordenados por apellido: ALVA, BENITES, CALLA, DAVILA, ESPINOZA (Ferro no tiene notas: no sale)
        assertThat(acta.filas().subList(0, 5)).extracting(f -> f.get(2))
                .containsExactly("ALVA", "BENITES", "CALLA", "DAVILA", "ESPINOZA");
        assertThat(acta.filas().get(0).get(0)).isEqualTo("1");
    }

    @Test
    void actaConsolidada_llevaSituacionNotaPuntajeYPromedioDeCadaEstudiante() {
        TablaReporte acta = reporteService.actaConsolidada(plan.getId(), ciclo1.getId(), periodo.getId());

        List<String> alva = fila(acta, "ALVA");
        // ARTE: 15 -> Logrado "L", nota 15, PTJ 15 x 4 = 60
        assertThat(alva.subList(5, 8)).containsExactly("L", "15", "60");
        // BIOLOGIA 16 -> "L" 16 64 | CALCULO 17 -> "L" 17 68 | DIDACTICA 19 -> "D" 19 76
        assertThat(alva.subList(8, 11)).containsExactly("L", "16", "64");
        assertThat(alva.subList(14, 17)).containsExactly("D", "19", "76");
        // totales: 16 creditos, PTJ 268, promedio 268 / 16 = 16.75
        assertThat(alva.subList(17, 20)).containsExactly("16", "268", "16.75");

        // un 14 es "En proceso" (E); un 8 es "Inicio" (I)
        assertThat(fila(acta, "BENITES").subList(14, 17)).containsExactly("I", "8", "32");
        // Davila solo tiene 2 notas: los otros dos cursos quedan en blanco y el promedio es de lo que hay
        List<String> davila = fila(acta, "DAVILA");
        assertThat(davila.subList(11, 17)).containsOnly("");
        assertThat(davila.subList(17, 20)).containsExactly("8", "120", "15.00");
    }

    @Test
    void actaConsolidada_terminaConElPromedioDeCadaCurso() {
        TablaReporte acta = reporteService.actaConsolidada(plan.getId(), ciclo1.getId(), periodo.getId());

        List<String> ultima = acta.filas().get(acta.filas().size() - 1);
        assertThat(ultima.get(2)).isEqualTo("PROMEDIO DEL CURSO");
        // ARTE: (15 + 15 + 8 + 15 + 15) / 5 = 13.60
        assertThat(ultima.get(6)).isEqualTo("13.60");
    }

    // ------------------------------------------------------------------ riesgo y promocion

    @Test
    void riesgo_aplicaLaReglaDeLosSetentaYCincoPorCiento() {
        TablaReporte riesgo = reporteService.riesgoYPromocion(plan.getId(), ciclo1.getId(), periodo.getId());

        // columnas: N, matricula, nombre, evaluados, cred ciclo, cred aprob, % aprob, promedio, promocion, riesgo, detalle
        List<String> alva = fila(riesgo, "ALVA");
        assertThat(alva.subList(3, 10)).containsExactly("4/4", "16", "16", "100%", "16.75", "PROMUEVE", "BAJO");

        // exactamente 12 de 16 creditos (75%) promueve, pero con un curso desaprobado queda en riesgo MEDIO
        List<String> benites = fila(riesgo, "BENITES");
        assertThat(benites.subList(5, 10)).containsExactly("12", "75%", "13.25", "PROMUEVE", "MEDIO");
        assertThat(benites.get(10)).contains("Desaprobado en: DIDACTICA (8)");

        // 8 de 16 (50%) y nada por cargar: ALTO
        List<String> calla = fila(riesgo, "CALLA");
        assertThat(calla.subList(8, 10)).containsExactly("NO PROMUEVE", "ALTO");
        assertThat(calla.get(10)).contains("no llega al 75%").contains("BIOLOGIA (9)");
    }

    @Test
    void riesgo_sinNotasCompletasNoConcluyeSiPuedeLlegarAlSetentaYCinco() {
        TablaReporte riesgo = reporteService.riesgoYPromocion(plan.getId(), ciclo1.getId(), periodo.getId());

        // Davila: aprobo 8 de 16 pero le faltan 8 creditos que podrian llevarlo al 100%: por definir
        List<String> davila = fila(riesgo, "DAVILA");
        assertThat(davila.subList(8, 10)).containsExactly("POR DEFINIR", "INCOMPLETO");
        assertThat(davila.get(10)).contains("Faltan notas: CALCULO, DIDACTICA");
        // Espinoza ya aprobo 12 de 16 (75%): promueve aunque falte una nota, y se avisa
        List<String> espinoza = fila(riesgo, "ESPINOZA");
        assertThat(espinoza.subList(8, 10)).containsExactly("PROMUEVE", "BAJO");
        assertThat(espinoza.get(10)).contains("Faltan notas: DIDACTICA");
    }

    @Test
    void riesgo_losDeMayorRiesgoVanPrimero() {
        TablaReporte riesgo = reporteService.riesgoYPromocion(plan.getId(), ciclo1.getId(), periodo.getId());

        assertThat(riesgo.filas()).extracting(f -> f.get(9))
                .containsExactly("ALTO", "INCOMPLETO", "MEDIO", "BAJO", "BAJO");
        assertThat(riesgo.subtitulo()).anyMatch(s -> s.contains("Riesgo alto: 1") && s.contains("Incompletos: 1"));
    }

    // ------------------------------------------------------------------ resultados por curso

    @Test
    void resultadosPorCurso_cuentaSituacionesAprobadosYPromedios() {
        TablaReporte r = reporteService.resultadosPorCurso(plan.getId(), ciclo1.getId(), periodo.getId());

        // columnas: N, curso, cred, evaluados, D, L, E, I, P, aprobados, desaprobados, %aprob, promedio, min, max
        List<String> arte = fila(r, "ARTE");
        assertThat(arte.subList(3, 15)).containsExactly("5", "0", "4", "0", "1", "0", "4", "1", "80%", "13.60", "8", "15");
        List<String> didactica = fila(r, "DIDACTICA");
        // Alva 19 (D), Benites 8 (I), Calla 15 (L): 3 evaluados, 2 aprobados, 1 desaprobado
        assertThat(didactica.subList(3, 12)).containsExactly("3", "1", "1", "0", "1", "0", "2", "1", "67%");
        List<String> total = r.filas().get(r.filas().size() - 1);
        assertThat(total.get(1)).isEqualTo("TOTAL");
        assertThat(total.get(3)).isEqualTo("17");   // 5 + 5 + 4 + 3 notas
    }

    // ------------------------------------------------------------------ cobertura y pendientes

    @Test
    void cobertura_comparaNotasCargadasConLasQueCorresponden() {
        TablaReporte c = reporteService.coberturaPorCiclo(plan.getId(), periodo.getId());

        // columnas: ciclo, cursos, estudiantes, esperadas, cargadas, faltan, %, estado
        List<String> primero = c.filas().get(0);
        assertThat(primero).containsExactly("PRIMER CICLO", "4", "5", "20", "17", "3", "85%", "Parcial");
        assertThat(c.filas().get(1)).containsExactly("SEGUNDO CICLO", "0", "0", "0", "0", "0", "-", "Sin notas");
    }

    @Test
    void pendientes_listaLosCursosQueFaltanYALosQueNoTienenNinguna() {
        TablaReporte p = reporteService.pendientes(plan.getId(), periodo.getId(), null);

        assertThat(p.filas()).hasSize(3);
        List<String> davila = fila(p, "DAVILA");
        assertThat(davila.get(3)).isEqualTo("PRIMER CICLO");
        assertThat(davila.get(4)).isEqualTo("2/4");
        assertThat(davila.get(5)).isEqualTo("CALCULO; DIDACTICA");
        assertThat(fila(p, "ESPINOZA").get(5)).isEqualTo("DIDACTICA");
        List<String> ferro = fila(p, "FERRO");
        assertThat(ferro.get(5)).isEqualTo("Sin ninguna nota en el periodo");
        assertThat(p.subtitulo()).anyMatch(s -> s.contains("incompletas: 2") && s.contains("sin ninguna nota: 1"));
    }

    @Test
    void pendientes_deUnCicloNoIncluyeALosSinNotas() {
        TablaReporte p = reporteService.pendientes(plan.getId(), periodo.getId(), ciclo1.getId());

        assertThat(p.filas()).hasSize(2);
        assertThat(p.filas()).noneMatch(f -> f.stream().anyMatch(c -> c.contains("FERRO")));
    }

    // ------------------------------------------------------------------ orden de merito

    private TablaReporte merito(ReporteService.AmbitoMerito ambito, Integer limite) {
        return reporteService.ordenMerito(plan.getId(), ambito, ciclo1.getId(), periodo.getId(), limite);
    }

    @Test
    void merito_losEmpatadosComparteElPuestoYElSiguienteSalta() {
        TablaReporte m = merito(ReporteService.AmbitoMerito.CICLO_PERIODO, null);

        // Davila y Espinoza tienen 15.00: ambos puesto 2 (sin desempatar por nombre) y el siguiente es el 4
        assertThat(m.filas()).extracting(f -> f.get(0)).containsExactly("1", "2", "2", "4", "5");
        assertThat(m.filas()).extracting(f -> f.get(2).split(",")[0].trim())
                .containsExactly("ALVA PEREZ", "DAVILA VEGA", "ESPINOZA LUNA", "BENITES RAMOS", "CALLA SOTO");
        assertThat(m.filas()).extracting(f -> f.get(4)).containsExactly("16.75", "15.00", "15.00", "13.25", "11.75");
    }

    @Test
    void merito_marcaTercioYQuintoSuperiorIncluyendoLosEmpatadosEnElCorte() {
        TablaReporte m = merito(ReporteService.AmbitoMerito.CICLO_PERIODO, null);

        // 5 estudiantes: quinto = 1 (16.75); tercio = ceil(5/3) = 2 -> el 2.o es 15.00 y entran los dos empatados
        assertThat(m.filas()).extracting(f -> f.get(5))
                .containsExactly("Quinto superior", "Tercio superior", "Tercio superior", "", "");
        assertThat(m.subtitulo()).anyMatch(s -> s.contains("Tercio superior: promedio de 15.00 o mas (3 estudiantes)")
                && s.contains("Quinto superior: 16.75 o mas (1)"));
    }

    @Test
    void merito_quienTieneCursosDesaprobadosONotasPorCargarIgualEntraConObservacion() {
        TablaReporte m = merito(ReporteService.AmbitoMerito.CICLO_PERIODO, null);

        assertThat(fila(m, "BENITES").get(6)).isEqualTo("1 curso desaprobado: DIDACTICA (8)");
        assertThat(fila(m, "CALLA").get(6)).isEqualTo("2 cursos desaprobados: ARTE (8), BIOLOGIA (9)");
        assertThat(fila(m, "DAVILA").get(6)).isEqualTo("Faltan notas de 2 cursos");
        assertThat(fila(m, "ESPINOZA").get(6)).isEqualTo("Faltan notas de 1 curso");
        assertThat(fila(m, "ALVA").get(6)).isEmpty();
    }

    @Test
    void merito_noIncluyeAQuienNoTieneNingunaNota() {
        TablaReporte m = merito(ReporteService.AmbitoMerito.CICLO_PERIODO, null);

        assertThat(m.filas()).noneMatch(f -> f.get(2).contains("FERRO"));
        assertThat(m.subtitulo()).anyMatch(s -> s.contains("Estudiantes en el orden: 5"));
    }

    @Test
    void merito_elLimiteDePuestosIncluyeALosEmpatadosEnElCorte() {
        TablaReporte m = merito(ReporteService.AmbitoMerito.CICLO_PERIODO, 2);

        // puestos 1 y 2: Alva y los dos empatados en el 2.o
        assertThat(m.filas()).extracting(f -> f.get(0)).containsExactly("1", "2", "2");
        assertThat(merito(ReporteService.AmbitoMerito.CICLO_PERIODO, 1).filas()).hasSize(1);
        assertThat(m.subtitulo()).anyMatch(s -> s.contains("primeros 2 puestos (3 estudiantes)"));
    }

    @Test
    void merito_porCicloVigenteUsaLaNotaDeRecuperacionDeOtroPeriodo() {
        TablaReporte m = merito(ReporteService.AmbitoMerito.CICLO_VIGENTE, null);

        // ARTE de Alva pasa de 15 a 20: (80 + 64 + 68 + 76) / 16 = 18.00
        assertThat(fila(m, "ALVA").get(4)).isEqualTo("18.00");
        assertThat(m.filas().get(0).get(2)).startsWith("ALVA");
        assertThat(m.subtitulo()).anyMatch(s -> s.contains("notas vigentes de cualquier periodo"));
    }

    @Test
    void merito_acumuladoDelPlanTomaLasNotasVigentesDeTodosLosCiclos() {
        TablaReporte m = reporteService.ordenMerito(plan.getId(), ReporteService.AmbitoMerito.PLAN_ACUMULADO, null, null, null);

        assertThat(fila(m, "ALVA").get(4)).isEqualTo("18.00");
        assertThat(fila(m, "DAVILA").get(4)).isEqualTo("15.00");
        // en el acumulado no se avisa de "faltan notas": los ciclos siguientes aun no se cursan
        assertThat(fila(m, "DAVILA").get(6)).isEmpty();
        assertThat(m.subtitulo()).anyMatch(s -> s.startsWith("General"));
    }

    @Test
    void merito_enElSegundoPeriodoSoloEstaQuienTieneNotasAhi() {
        TablaReporte m = reporteService.ordenMerito(plan.getId(), ReporteService.AmbitoMerito.CICLO_PERIODO, ciclo1.getId(),
                periodo2.getId(), null);

        assertThat(m.filas()).hasSize(1);
        assertThat(m.filas().get(0).subList(2, 7).get(0)).startsWith("ALVA");
        assertThat(m.filas().get(0).get(4)).isEqualTo("20.00");
        assertThat(m.filas().get(0).get(6)).isEqualTo("Faltan notas de 3 cursos");
    }

    // ------------------------------------------------------------------ servicio + exportadores

    @Test
    void cadaReporteSeExportaAPdfYAExcel() throws Exception {
        java.nio.file.Path carpeta = Files.createTempDirectory("sigfa-export-");
        List<TablaReporte> reportes = List.of(
                reporteService.actaConsolidada(plan.getId(), ciclo1.getId(), periodo.getId()),
                reporteService.resultadosPorCurso(plan.getId(), ciclo1.getId(), periodo.getId()),
                reporteService.riesgoYPromocion(plan.getId(), ciclo1.getId(), periodo.getId()),
                reporteService.coberturaPorCiclo(plan.getId(), periodo.getId()),
                reporteService.pendientes(plan.getId(), periodo.getId(), null));
        String institucion = reporteService.nombreInstitucion();
        assertThat(institucion).isEqualTo("IESPP Juliaca");

        int n = 0;
        for (TablaReporte r : reportes) {
            java.nio.file.Path pdf = carpeta.resolve("r" + n + ".pdf");
            java.nio.file.Path xlsx = carpeta.resolve("r" + n++ + ".xlsx");
            exportadorPdf.escribir(r, institucion, pdf);
            exportadorExcel.escribir(r, institucion, xlsx);
            try (var doc = org.apache.pdfbox.pdmodel.PDDocument.load(pdf.toFile())) {
                assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc)).contains(r.titulo(), "IESPP Juliaca");
            }
            try (var libro = new org.apache.poi.xssf.usermodel.XSSFWorkbook(Files.newInputStream(xlsx))) {
                assertThat(libro.getSheetAt(0).getLastRowNum()).isGreaterThan(r.filas().size());
            }
        }
    }

    // ------------------------------------------------------------------ cuadro de honor por especialidad

    @Test
    void cuadroDeHonor_unaFranjaPorEspecialidadConSusTresPrimerosLugaresYEmpatesCompartidos() {
        // una segunda especialidad sin ninguna nota: igual debe aparecer, avisando que no tiene
        programaEstudioService.crear("VAC", "Especialidad Vacia", null, 10);

        TablaReporte honor = reporteService.cuadroDeHonor(periodo.getId(), 3);

        assertThat(honor.titulo()).isEqualTo("CUADRO DE HONOR POR ESPECIALIDAD");
        assertThat(honor.firmas()).isTrue();
        // dos franjas (Educacion Reportes y Especialidad Vacia), en orden alfabetico, con el texto de la especialidad
        assertThat(honor.secciones()).hasSize(2);
        List<String> franjas = honor.secciones().stream().sorted().map(i -> TablaReporte.textoDeSeccion(honor.filas().get(i))).toList();
        assertThat(franjas.get(0)).startsWith("EDUCACION REPORTES").contains("5 estudiantes con notas");
        assertThat(franjas.get(1)).startsWith("ESPECIALIDAD VACIA").contains("0 estudiantes");
        // Alva 16.75 (1.o); Davila y Espinoza 15.00 empatan (2.o los dos); Benites 13.25 seria 4.o y no sale
        List<List<String>> filasHonor = honor.filas().stream().filter(f -> f.get(0).endsWith("lugar")).toList();
        assertThat(filasHonor).extracting(f -> f.get(0)).containsExactly("Primer lugar", "Segundo lugar", "Segundo lugar");
        assertThat(filasHonor).extracting(f -> f.get(2)).satisfiesExactly(
                n -> assertThat(n).startsWith("ALVA"), n -> assertThat(n).startsWith("DAVILA"), n -> assertThat(n).startsWith("ESPINOZA"));
        assertThat(filasHonor.get(0).get(5)).isEqualTo("16.75");
        assertThat(filasHonor.get(0).get(3)).isEqualTo("PRIMER CICLO");
        // Davila solo tiene 2 de 4 notas: entra con su observacion
        assertThat(filasHonor.get(1).get(6)).contains("Faltan notas de 2 cursos");
        // la especialidad vacia lo dice
        assertThat(honor.filas().stream().anyMatch(f -> f.get(2).equals("Sin notas cargadas en este periodo"))).isTrue();
        assertThat(honor.filas().stream().map(f -> f.get(2)).anyMatch(n -> n.startsWith("BENITES"))).isFalse();
    }

    @Test
    void cuadroDeHonor_conMasLugaresIncluyeAlSiguienteYValidaElNumero() {
        TablaReporte honor = reporteService.cuadroDeHonor(periodo.getId(), 4);
        assertThat(honor.filas().stream().map(f -> f.get(2)).anyMatch(n -> n.startsWith("BENITES"))).isTrue();
        assertThat(honor.filas().stream().map(f -> f.get(0))).contains("4° lugar");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> reporteService.cuadroDeHonor(periodo.getId(), 0))
                .hasMessageContaining("al menos 1");
    }

    @Test
    void cuadroDeHonor_sePuedeExportarAUnSoloPdfYExcelConLasFranjas() throws IOException {
        TablaReporte honor = reporteService.cuadroDeHonor(periodo.getId(), 3);
        java.nio.file.Path carpeta = Files.createTempDirectory("sigfa-honor-");
        java.nio.file.Path pdf = carpeta.resolve("honor.pdf");
        java.nio.file.Path xlsx = carpeta.resolve("honor.xlsx");
        exportadorPdf.escribir(honor, "IESPP Juliaca", pdf);
        exportadorExcel.escribir(honor, "IESPP Juliaca", xlsx);
        try (var doc = org.apache.pdfbox.pdmodel.PDDocument.load(pdf.toFile())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);   // todas las especialidades en una sola hoja
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc))
                    .contains("CUADRO DE HONOR POR ESPECIALIDAD", "EDUCACION REPORTES", "Primer lugar", "Segundo lugar", "ALVA");
        }
        try (var libro = new org.apache.poi.xssf.usermodel.XSSFWorkbook(Files.newInputStream(xlsx))) {
            assertThat(libro.getSheetAt(0).getNumMergedRegions()).isGreaterThanOrEqualTo(honor.secciones().size());
        }
    }
}
