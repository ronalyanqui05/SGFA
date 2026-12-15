package pe.edu.sigfa.reporte;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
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
 * Historial de desaprobados: estudiantes de un ciclo en un periodo y los cursos que desaprobaron antes.
 * Ciclo 1 = ARTE, BIOLOGIA; ciclo 2 = CALCULO, DIDACTICA. Periodos 2041-I, 2041-II y 2042-I (el ultimo con notas).
 * Alva: desaprobo ARTE en 2041-I y lo recupero en 2041-II. Benites: desaprobo ARTE y sigue sin aprobarlo.
 * Calla: todo aprobado. Davila: cursa el ciclo 1 en 2042-I (no es del ciclo 2).
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class HistorialDesaprobadosTest {

    @BeforeAll
    static void baseAislada() throws IOException {
        System.setProperty("sigfa.home-dir", Files.createTempDirectory("sigfa-historial-test-home-").toString());
    }

    @Autowired
    private ReporteService reporteService;
    @Autowired
    private pe.edu.sigfa.ficha.service.FichaService fichaService;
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
    private static Ciclo ciclo2;
    private static PeriodoAcademico p1;
    private static PeriodoAcademico p2;
    private static PeriodoAcademico p3;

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
        var programa = programaEstudioService.crear("HST", "Educacion Historial", null, 10);
        plan = planEstudioService.crear(programa.getId(), "HS-1", "Plan de historial", null, null);
        ciclo1 = cicloService.crear(plan.getId(), 1, "Ciclo I", 1);
        ciclo2 = cicloService.crear(plan.getId(), 2, "Ciclo II", 2);
        int orden = 1;
        for (String nombre : List.of("ARTE", "BIOLOGIA")) {
            planCursoService.asignar(plan.getId(), ciclo1.getId(),
                    cursoService.crear("HST-" + orden, nombre, 4, null, null).getId(), orden++, true);
        }
        for (String nombre : List.of("CALCULO", "DIDACTICA")) {
            planCursoService.asignar(plan.getId(), ciclo2.getId(),
                    cursoService.crear("HST-" + orden, nombre, 4, null, null).getId(), orden++, true);
        }
        p1 = periodoAcademicoService.crear("2041-I", 2041, null, null, null);
        p2 = periodoAcademicoService.crear("2041-II", 2041, null, null, null);
        p3 = periodoAcademicoService.crear("2042-I", 2042, null, null, null);
        periodoAcademicoService.crear("2043-I", 2043, null, null, null); // futuro, sin notas

        Trayectoria alva = estudiante("81000001", "ALVA", "PEREZ", "Ana");
        notas(alva, p1, ciclo1, 8.0, 15.0);
        notas(alva, p2, ciclo1, 14.0, null);      // recupera ARTE
        notas(alva, p3, ciclo2, 15.0, 16.0);
        // la observacion escrita en una nota (p. ej. SUBSANADO 2042-I o el numero de RD) es la que sale en el reporte
        List<PlanCurso> cursosCiclo2 = planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo2.getId());
        registroAcademicoService.guardarMasivo(alva.getId(), p3.getId(), List.of(new ItemNota(cursosCiclo2.get(1).getId(), 17.0,
                situacionRepository.findByCodigo(EscalaLiteral.LOGRADO).orElseThrow().getId(), "S-2042-I")));
        Trayectoria benites = estudiante("81000002", "BENITES", "RAMOS", "Beto");
        notas(benites, p1, ciclo1, 9.0, 12.0);    // desaprueba ARTE y no lo recupera
        notas(benites, p3, ciclo2, 7.0, 15.0);    // y desaprueba CALCULO en el periodo
        Trayectoria calla = estudiante("81000003", "CALLA", "SOTO", "Carla");
        notas(calla, p1, ciclo1, 15.0, 15.0);
        notas(calla, p3, ciclo2, 15.0, 15.0);
        Trayectoria davila = estudiante("81000004", "DAVILA", "VEGA", "Dino");
        notas(davila, p1, ciclo1, 5.0, 15.0);
        notas(davila, p3, ciclo1, 13.0, 13.0);    // sigue en el ciclo 1: no sale al pedir el ciclo 2
        // Galvez: solo tiene notas desde el ciclo 2 (2041-II): se traslado, los cursos del ciclo 1 no son pendientes
        Trayectoria galvez = estudiante("81000006", "GALVEZ", "RIOS", "Gina");
        notas(galvez, p2, ciclo2, 14.0, 15.0);
        // Huaman: cursó el ciclo 1 en otra especialidad (plan 2, 2041-I) y se paso a esta con notas desde el ciclo 2: traslado interno
        var programa2 = programaEstudioService.crear("HS2", "Educacion Historial 2", null, 10);
        var plan2 = planEstudioService.crear(programa2.getId(), "HS-2", "Plan de historial 2", null, null);
        var ciclo2enPlan2 = cicloService.crear(plan2.getId(), 1, "Ciclo I", 1);
        var musica = cursoService.crear("HST-9", "MUSICA", 4, null, null);
        planCursoService.asignar(plan2.getId(), ciclo2enPlan2.getId(), musica.getId(), 1, true);
        var huaman = estudianteService.crear("81000007", "81000007", "Hugo", "HUAMAN", "LUNA", null, null, null, null, null);
        Trayectoria huamanOrigen = trayectoriaService.iniciar(huaman.getId(), programa2.getId(), plan2.getId(), null, "prueba");
        registroAcademicoService.guardarMasivo(huamanOrigen.getId(), p1.getId(), List.of(new ItemNota(
                planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo2enPlan2.getId()).get(0).getId(), 15.0,
                situacionRepository.findByCodigo(EscalaLiteral.LOGRADO).orElseThrow().getId(), null)));
        Trayectoria huamanDestino = trayectoriaService.cambiarPlan(huaman.getId(), programa.getId(), plan.getId(), null, "cambio");
        notas(huamanDestino, p2, ciclo2, 12.0, 13.0);
        // Elias: sus notas del ciclo 1 en 2042-I dicen PARA SUBSANACION (como en las actas): aun no esta promovido
        Trayectoria elias = estudiante("81000005", "ELIAS", "SOTO", "Eva");
        List<PlanCurso> cursosCiclo1 = planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo1.getId());
        Long inicio = situacionRepository.findByCodigo(EscalaLiteral.INICIO).orElseThrow().getId();
        registroAcademicoService.guardarMasivo(elias.getId(), p3.getId(), List.of(
                new ItemNota(cursosCiclo1.get(0).getId(), 5.0, inicio, "PARA SUBSANACIÓN"),
                new ItemNota(cursosCiclo1.get(1).getId(), 7.0, inicio, "PARA SUBSANACIÓN")));
        // Jara: es de ciclo X y rindio en 2042-I cursos del ciclo 1: no cuenta como estudiante del ciclo 1
        Trayectoria jara = estudiante("81000008", "JARA", "PAZ", "Ines");
        registroAcademicoService.guardarMasivo(jara.getId(), p3.getId(), List.of(
                new ItemNota(cursosCiclo1.get(0).getId(), 13.0, situacionRepository.findByCodigo(EscalaLiteral.PROCESO).orElseThrow().getId(), "ESTUDIANTE DE X CICLO"),
                new ItemNota(cursosCiclo1.get(1).getId(), 12.0, situacionRepository.findByCodigo(EscalaLiteral.PROCESO).orElseThrow().getId(), "ESTUDIANTE DE X CICLO")));
        armado = true;
    }

    private Trayectoria estudiante(String dni, String paterno, String materno, String nombres) {
        var e = estudianteService.crear(dni, dni, nombres, paterno, materno, null, null, null, null, null);
        return trayectoriaService.iniciar(e.getId(), plan.getPrograma().getId(), plan.getId(), null, "prueba");
    }

    private void notas(Trayectoria t, PeriodoAcademico periodo, Ciclo ciclo, Double primero, Double segundo) {
        List<PlanCurso> cursos = planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo.getId());
        List<ItemNota> items = new ArrayList<>();
        Double[] notas = {primero, segundo};
        for (int i = 0; i < notas.length; i++) {
            if (notas[i] != null) {
                Long situacionId = situacionRepository.findByCodigo(EscalaLiteral.codigoPara(notas[i])).orElseThrow().getId();
                items.add(new ItemNota(cursos.get(i).getId(), notas[i], situacionId, null));
            }
        }
        registroAcademicoService.guardarMasivo(t.getId(), periodo.getId(), items);
    }

    private static List<String> fila(TablaReporte t, String contiene) {
        return t.filas().stream().filter(f -> f.stream().anyMatch(c -> c.contains(contiene))).findFirst().orElseThrow();
    }

    @Test
    void elUltimoPeriodoConNotasEsElMasRecienteQueTieneNotas() {
        assertThat(reporteService.ultimoPeriodoConNotas()).get().extracting(PeriodoAcademico::getNombre).isEqualTo("2042-I");
    }

    @Test
    void soloEntranLosQueCursanElCicloEnElPeriodoAgrupadosPorEspecialidad() {
        TablaReporte t = reporteService.historialDesaprobados(p3.getId(), 2);

        assertThat(t.titulo()).isEqualTo("HISTORIAL DE CURSOS DESAPROBADOS");
        // 1 fila de seccion (la especialidad) + Alva, Benites y Calla; Davila sigue en el ciclo 1
        assertThat(t.filas()).hasSize(4);
        assertThat(t.secciones()).containsExactly(0);
        assertThat(TablaReporte.textoDeSeccion(t.filas().get(0))).contains("EDUCACION HISTORIAL").contains("3 estudiantes");
        assertThat(t.filas().stream().skip(1).map(f -> f.get(2))).containsExactly("BENITES RAMOS, Beto", "ALVA PEREZ, Ana",
                "CALLA SOTO, Carla");
    }

    @Test
    void distingueEntrePendientesRecuperadosYSinDesaprobados() {
        TablaReporte t = reporteService.historialDesaprobados(p3.getId(), 2);

        // columnas: N°, Matricula, Apellidos y nombres, Desaprob. en el periodo, anteriores, pendientes, Situacion, Detalle
        List<String> benites = fila(t, "BENITES");
        assertThat(benites.subList(3, 7)).containsExactly("1", "1", "1", "CON PENDIENTES");
        assertThat(benites.get(7)).contains("PRIMER CICLO - ARTE: 9 (2041-I)").endsWith("PENDIENTE");

        List<String> alva = fila(t, "ALVA");
        assertThat(alva.subList(3, 7)).containsExactly("0", "1", "0", "RECUPERADOS");
        assertThat(alva.get(7)).contains("ARTE: 8 (2041-I)").contains("recuperado con 14 (2041-II)");

        List<String> calla = fila(t, "CALLA");
        assertThat(calla.subList(3, 7)).containsExactly("0", "0", "0", "SIN DESAPROBADOS");
        assertThat(calla.get(7)).isEmpty();
    }

    @Test
    void conPeriodoYCicloSinEstudiantesNoHayFilas() {
        assertThat(reporteService.historialDesaprobados(p1.getId(), 2).filas()).isEmpty();
    }

    @Test
    void elPeriodoElegidoEsElLimite_losPosterioresNoCuentan() {
        // en 2041-II (ciclo 1) Alva y Benites aun no recuperaron nada: lo de 2042-I es posterior
        TablaReporte t = reporteService.historialDesaprobados(p2.getId(), 1);
        List<String> alva = fila(t, "ALVA");
        // en 2041-II solo hay registro de ARTE (14) y el desaprobado anterior es de 2041-I: recuperado
        assertThat(alva.subList(4, 7)).containsExactly("1", "0", "RECUPERADOS");
        assertThat(t.filas().stream().map(f -> f.get(2))).doesNotContain("BENITES RAMOS, Beto");
    }

    @Test
    void lasFichasDelGrupoSalenEnUnSoloPdfConTodosLosCursosPorCiclo() throws Exception {
        var ids = reporteService.trayectoriasDelHistorial(p3.getId(), 2, java.util.Set.of());
        assertThat(ids).hasSize(3);

        byte[] pdf = fichaService.generarLote(ids, "FICHA ACADEMICA - REPORTE INTERNO");

        try (var doc = org.apache.pdfbox.pdmodel.PDDocument.load(pdf)) {
            String texto = new org.apache.pdfbox.text.PDFTextStripper().getText(doc);
            assertThat(doc.getNumberOfPages()).isGreaterThanOrEqualTo(3);   // una ficha por estudiante, como minimo
            assertThat(texto).contains("ALVA", "BENITES", "CALLA", "REPORTE INTERNO", "ARTE", "DIDACTICA")
                    .doesNotContain("BORRADOR");
            // la ficha dice SUBSANADO + periodo en el curso que se desaprobo y luego se aprobo (Alva: ARTE 8 -> 14), y respeta la observacion escrita
            assertThat(texto.replaceAll("\\s+", " ")).contains("S-2041-II", "S-2042-I");
        }
        // solo los marcados en la tabla (por DNI)
        assertThat(reporteService.trayectoriasDelHistorial(p3.getId(), 2, java.util.Set.of("81000002"))).hasSize(1);
    }

    @Test
    void lasFichasDelGrupoEnExcelTraenCursoNotaYObservacionPorCiclo() throws Exception {
        var fichas = reporteService.fichasDelGrupo(p3.getId(), 2, java.util.Set.of());
        assertThat(fichas).hasSize(1);
        assertThat(fichas.get(0).estudiantes()).extracting(e -> e.nombre())
                .containsExactly("ALVA PEREZ, Ana", "BENITES RAMOS, Beto", "CALLA SOTO, Carla");
        var alva = fichas.get(0).estudiantes().get(0);
        // todos los ciclos del plan y todos sus cursos
        assertThat(alva.ciclos()).extracting(c -> c.titulo()).containsExactly("PRIMER CICLO", "SEGUNDO CICLO");
        var arte = alva.ciclos().get(0).cursos().get(0);
        assertThat(arte.nombre()).isEqualTo("ARTE");
        assertThat(arte.nota()).isEqualTo(14.0);
        assertThat(arte.observacion()).isEqualTo("SUBSANADO: 8 (2041-I) -> 14 (2041-II)");
        assertThat(alva.ciclos().get(1).cursos()).extracting(c -> c.nota()).containsExactly(15.0, 17.0);
        assertThat(alva.ciclos().get(1).cursos().get(1).observacion()).isEqualTo("S-2042-I");
        assertThat(alva.ciclos().get(1).cursos().get(0).observacion()).isEmpty();
        var benites = fichas.get(0).estudiantes().get(1);
        assertThat(benites.ciclos().get(0).cursos().get(0).observacion()).isEqualTo("PENDIENTE");
        assertThat(benites.ciclos().get(1).cursos().get(0).nota()).isEqualTo(7.0);
        assertThat(benites.ciclos().get(1).cursos().get(0).observacion()).isEqualTo("PENDIENTE");   // un solo intento, sin desaprobados antes
        assertThat(benites.ciclos().get(1).cursos().get(1).observacion()).isEmpty();
    }

    @Test
    void elExcelDeFichasTieneUnaPestanaPorEspecialidadYLasFichasUnaTrasOtra() throws Exception {
        var fichas = reporteService.fichasDelGrupo(p3.getId(), 2, java.util.Set.of());
        java.nio.file.Path xlsx = Files.createTempFile("fichas-", ".xlsx");
        TablaReporte resumen = reporteService.historialDesaprobados(p3.getId(), 2);
        new pe.edu.sigfa.reporte.service.ExportadorExcel().escribirFichas(fichas, List.of("Periodo: 2042-I"), "IESPP", xlsx, resumen);
        try (var libro = new org.apache.poi.xssf.usermodel.XSSFWorkbook(Files.newInputStream(xlsx))) {
            assertThat(libro.getNumberOfSheets()).isEqualTo(2);   // RESUMEN + la especialidad
            assertThat(libro.getSheetName(0)).isEqualTo("RESUMEN");
            // un curso por fila: el nombre en una celda y su nota en la siguiente
            var hoja = libro.getSheetAt(1);
            boolean arteConNota = false;
            for (var fila : hoja) {
                if (fila.getCell(0) != null && "ARTE".equals(fila.getCell(0).toString()) && fila.getCell(1) != null
                        && fila.getCell(1).getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                        && fila.getCell(1).getNumericCellValue() == 14.0) {
                    arteConNota = true;
                }
            }
            assertThat(arteConNota).isTrue();
            var texto = new StringBuilder();
            hoja.forEach(f -> f.forEach(c -> texto.append(c).append('|')));
            assertThat(texto.toString()).contains("ALVA PEREZ, Ana", "BENITES RAMOS, Beto", "PRIMER CICLO", "SEGUNDO CICLO",
                    "Curso", "Observaciones", "SUBSANADO: 8 (2041-I) -> 14 (2041-II)", "PENDIENTE");
            assertThat(texto.toString()).doesNotContain("Creditos", "Puntaje");
        }
    }

    @Test
    void elCheckListMarcaSiONoEnPendientesYDaSoloLosPeriodos() throws Exception {
        var fichas = reporteService.fichasDelGrupo(p3.getId(), 2, java.util.Set.of());
        TablaReporte t = reporteService.checklistDePendientes(fichas, "2042-I", 2);

        assertThat(t.titulo()).isEqualTo("CHECK LIST DE PENDIENTES");
        assertThat(t.columnas()).containsExactly("N°", "DNI", "Apellidos y nombres", "SI", "NO", "Total",
                "Por subsanacion (desaprobados)", "Sin nota", "De la subsanacion", "De los pendientes",
                "Tipo de traslado", "Desde el ciclo", "Cursos que no cuentan");
        assertThat(t.grupos().stream().mapToInt(g -> g.columnas()).sum()).isEqualTo(t.columnas().size());
        // columnas: N°, DNI, nombre, SI, NO, Total, Desaprobados, Sin nota, Periodo subsanacion, Periodo pendientes
        // Alva: ARTE subsanado en 2041-II y DIDACTICA con S-2042-I -> sin pendientes
        List<String> alva = fila(t, "ALVA");
        assertThat(alva.subList(3, 10)).containsExactly("", "X", "0", "0", "0", "2041-II, 2042-I", "");
        // Benites: ARTE 9 (2041-I) y CALCULO 7 (2042-I) desaprobados -> 2 pendientes por subsanacion
        List<String> benites = fila(t, "BENITES");
        assertThat(benites.subList(3, 10)).containsExactly("X", "", "2", "2", "0", "", "2041-I, 2042-I");
        // Calla: todo aprobado
        assertThat(fila(t, "CALLA").subList(3, 8)).containsExactly("", "X", "0", "0", "0");
        assertThat(t.subtitulo().get(3)).contains("Estudiantes: 3", "Con pendientes: 1", "Sin pendientes: 2");
    }

    @Test
    void elCheckListCuentaLosCursosSinNotaYElExcelLoLleva() throws Exception {
        // pidiendo hasta el ciclo 2, los de Davila (solo cursa el ciclo 1) no entran; con el ciclo 2 elegido, el ciclo 3 no existe
        var fichas = reporteService.fichasDelGrupo(p3.getId(), 1, java.util.Set.of());
        TablaReporte t = reporteService.checklistDePendientes(fichas, "2042-I", 2);
        // Davila: ciclo 1 aprobado (ARTE 5 en 2041-I y 13 en 2042-I = subsanado); en el ciclo 2 no tiene ningun curso con nota -> 2 sin nota
        List<String> davila = fila(t, "DAVILA");
        assertThat(davila.subList(3, 10)).containsExactly("X", "", "2", "0", "2", "2042-I", "");

        java.nio.file.Path xlsx = Files.createTempFile("checklist-", ".xlsx");
        new pe.edu.sigfa.reporte.service.ExportadorExcel().escribirFichas(fichas, List.of("Periodo: 2042-I"), "IESPP", xlsx,
                reporteService.historialDesaprobados(p3.getId(), 1), t);
        try (var libro = new org.apache.poi.xssf.usermodel.XSSFWorkbook(Files.newInputStream(xlsx))) {
            assertThat(libro.getSheetName(0)).isEqualTo("RESUMEN");
            assertThat(libro.getSheetName(1)).isEqualTo("CHECK LIST");
            var texto = new StringBuilder();
            libro.getSheetAt(1).forEach(f -> f.forEach(c -> texto.append(c).append('|')));
            assertThat(texto.toString()).contains("TIENE PENDIENTES", "DAVILA VEGA, Dino", "De los pendientes");
        }
    }

    @Test
    void losEstudiantesParaSubsanacionNoSeConsideranEnElCicloNiEnLasFichas() {
        TablaReporte t = reporteService.historialDesaprobados(p3.getId(), 1);
        assertThat(t.filas().stream().map(f -> f.get(2))).contains("DAVILA VEGA, Dino").doesNotContain("ELIAS SOTO, Eva", "JARA PAZ, Ines");
        assertThat(t.subtitulo()).anyMatch(l -> l.contains("No se consideran 2 estudiante(s)") && l.contains("PARA SUBSANACION")
                && l.contains("ESTUDIANTE DE X CICLO"));

        var fichas = reporteService.fichasDelGrupo(p3.getId(), 1, java.util.Set.of());
        assertThat(fichas.stream().flatMap(g -> g.estudiantes().stream()).map(e -> e.nombre()))
                .containsExactly("DAVILA VEGA, Dino");
        assertThat(reporteService.trayectoriasDelHistorial(p3.getId(), 1, java.util.Set.of())).hasSize(1);
    }

    @Test
    void losQueSoloTienenNotasEnLosUltimosCiclosSeTratanComoTrasladados() throws Exception {
        var fichas = reporteService.fichasDelGrupo(p2.getId(), 2, java.util.Set.of());
        var galvez = fichas.get(0).estudiantes().get(0);
        assertThat(galvez.nombre()).isEqualTo("GALVEZ RIOS, Gina");
        assertThat(galvez.cicloInicio()).isEqualTo(2);
        // ciclo 1 (sin ninguna nota, anterior al primero con notas) = TRASLADO; ciclo 2 con sus notas
        assertThat(galvez.ciclos().get(0).cursos()).allSatisfy(c -> {
            assertThat(c.traslado()).isTrue();
            assertThat(c.observacion()).isEqualTo("TRASLADO EXTERNO");
        });
        assertThat(galvez.ciclos().get(1).cursos()).extracting(c -> c.nota()).containsExactly(14.0, 15.0);

        // el check list: no tiene pendientes aunque el ciclo 1 este sin nota, y dice desde que ciclo y cuantos cursos no cuentan
        TablaReporte t = reporteService.checklistDePendientes(fichas, "2041-II", 2);
        List<String> fila = fila(t, "GALVEZ");
        assertThat(fila.subList(3, 13)).containsExactly("", "X", "0", "0", "0", "", "", "EXTERNO", "2", "2");
        assertThat(t.columnas()).endsWith("Tipo de traslado", "Desde el ciclo", "Cursos que no cuentan");

        // y la ficha academica lo dice en Observaciones
        byte[] pdf = fichaService.generarLote(reporteService.trayectoriasDelHistorial(p2.getId(), 2, java.util.Set.of()), "REPORTE INTERNO");
        try (var doc = org.apache.pdfbox.pdmodel.PDDocument.load(pdf)) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc).replaceAll("\\s+", " "))
                    .contains("GALVEZ RIOS, Gina", "TRASLADO EXTERNO", "HUAMAN LUNA, Hugo", "TRASLADO INTERNO");
        }
    }

    @Test
    void laFichaDistingueElTrasladoInternoDelExterno() throws Exception {
        var fichas = reporteService.fichasDelGrupo(p2.getId(), 2, java.util.Set.of());
        var porNombre = fichas.get(0).estudiantes().stream().collect(java.util.stream.Collectors.toMap(e -> e.nombre(), e -> e));
        assertThat(porNombre.get("GALVEZ RIOS, Gina").tipoTraslado()).isEqualTo("EXTERNO");
        assertThat(porNombre.get("GALVEZ RIOS, Gina").ciclos().get(0).cursos().get(0).observacion()).isEqualTo("TRASLADO EXTERNO");
        assertThat(porNombre.get("HUAMAN LUNA, Hugo").tipoTraslado()).isEqualTo("INTERNO");
        assertThat(porNombre.get("HUAMAN LUNA, Hugo").ciclos().get(0).cursos().get(0).observacion()).isEqualTo("TRASLADO INTERNO");
        // quien tiene notas desde el primer ciclo no es traslado
        var desdeElInicio = reporteService.fichasDelGrupo(p3.getId(), 2, java.util.Set.of()).get(0).estudiantes();
        assertThat(desdeElInicio).extracting(e -> e.tipoTraslado()).containsOnly("");
    }

    @Test
    void laObservacionEscritaSolaSeGuardaYLaFichaMuestraLaNotaVigenteYLaObservacionCompleta() throws Exception {
        Trayectoria z = estudiante("81000009", "ZAMORA", "VEGA", "Zoe");
        List<PlanCurso> c1 = planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo1.getId());
        Long proceso = situacionRepository.findByCodigo(EscalaLiteral.PROCESO).orElseThrow().getId();
        Long retirado = situacionRepository.findByCodigo("RETIRADO").orElseThrow().getId();
        // BIOLOGIA: 15 en 2041-I y despues, en 2041-II, un registro solo con la situacion Retirado (sin nota)
        registroAcademicoService.guardarMasivo(z.getId(), p1.getId(), List.of(new ItemNota(c1.get(1).getId(), 15.0, proceso, null, true)));
        registroAcademicoService.guardarMasivo(z.getId(), p2.getId(), List.of(
                new ItemNota(c1.get(0).getId(), 14.0, proceso, null, true),
                new ItemNota(c1.get(1).getId(), null, retirado, null, true)));

        // solo cambia la observacion (misma nota y situacion): antes esto no se guardaba
        String larga = "RESOLUCION DIRECTORAL N 456-2023-DG-IESPP-JULIACA SUBSANADO";
        registroAcademicoService.guardarMasivo(z.getId(), p2.getId(), List.of(new ItemNota(c1.get(0).getId(), 14.0, proceso, larga, true)));
        var cursos = fichaService.construirDatos(z.getId()).ciclos().get(0).filas();
        var arte = cursos.stream().filter(f -> f.getCursoNombre().equals("ARTE")).findFirst().orElseThrow();
        var biologia = cursos.stream().filter(f -> f.getCursoNombre().equals("BIOLOGIA")).findFirst().orElseThrow();
        assertThat(arte.getNotaFinal()).isEqualTo(14.0);
        assertThat(arte.getObservacion()).isEqualTo(larga);
        // la nota vigente es la que tiene nota (15), no el registro posterior sin nota
        assertThat(biologia.getNotaFinal()).isEqualTo(15.0);

        // y en el PDF salen la nota y la observacion completa (la columna es ancha y el texto crece hacia abajo)
        byte[] pdf = fichaService.generarLote(List.of(z.getId()), "REPORTE INTERNO");
        try (var doc = org.apache.pdfbox.pdmodel.PDDocument.load(pdf)) {
            String texto = new org.apache.pdfbox.text.PDFTextStripper().getText(doc).replaceAll("\\s+", "");
            assertThat(texto).contains("RESOLUCIONDIRECTORALN456-2023-DG-IESPP-JULIACASUBSANADO").contains("ARTE14.0");
        }

        // borrar la observacion desde la pantalla la limpia
        registroAcademicoService.guardarMasivo(z.getId(), p2.getId(), List.of(new ItemNota(c1.get(0).getId(), 14.0, proceso, null, true)));
        assertThat(fichaService.construirDatos(z.getId()).ciclos().get(0).filas().stream()
                .filter(f -> f.getCursoNombre().equals("ARTE")).findFirst().orElseThrow().getObservacion()).isNull();

        // una carga desde un archivo (observacion no editable) con observacion vacia no borra la que ya tenia
        registroAcademicoService.guardarMasivo(z.getId(), p2.getId(), List.of(new ItemNota(c1.get(0).getId(), 14.0, proceso, "SUBSANADO 2041-II", true)));
        registroAcademicoService.guardarMasivo(z.getId(), p2.getId(), List.of(new ItemNota(c1.get(0).getId(), 14.0, proceso, null)));
        assertThat(fichaService.construirDatos(z.getId()).ciclos().get(0).filas().stream()
                .filter(f -> f.getCursoNombre().equals("ARTE")).findFirst().orElseThrow().getObservacion()).isEqualTo("SUBSANADO 2041-II");
    }
}
