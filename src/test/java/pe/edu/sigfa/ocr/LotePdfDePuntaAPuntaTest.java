package pe.edu.sigfa.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.ocr.service.LectorReportesPdf;
import pe.edu.sigfa.ocr.service.LectorReportesPdf.HojaLeida;
import pe.edu.sigfa.ocr.service.ResolutorReporte;
import pe.edu.sigfa.ocr.service.ResolutorReporte.Estado;
import pe.edu.sigfa.ocr.service.ResolutorReporte.Propuesta;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.CursoService;
import pe.edu.sigfa.programa.service.PlanCursoService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

/**
 * Todo el recorrido del PDF con muchas fichas: se arma un PDF real, se lee con OCR (incluida una hoja de costado),
 * el resolutor decide el estado de cada hoja y solo se guardan las LISTO. No hay mocks: Tesseract, PDFBox y la base.
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class LotePdfDePuntaAPuntaTest {

    private static final float ALTO = PDRectangle.A4.getHeight();

    @BeforeAll
    static void baseAislada() throws IOException {
        System.setProperty("sigfa.home-dir", Files.createTempDirectory("sigfa-lote-test-home-").toString());
    }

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
    private PeriodoAcademicoService periodoAcademicoService;
    @Autowired
    private LectorReportesPdf lector;
    @Autowired
    private ResolutorReporte resolutor;
    @Autowired
    private EstudianteRepository estudianteRepository;
    @Autowired
    private TrayectoriaService trayectoriaService;
    @Autowired
    private RegistroAcademicoService registroAcademicoService;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    private static AdminBootstrapResult.Credenciales credenciales;
    private static Ciclo ciclo1;

    @BeforeEach
    void preparar() {
        if (credenciales == null) {
            credenciales = adminBootstrapResult.consumir().orElseThrow();
        }
        authService.cerrarSesion();
        authService.autenticar(credenciales.username(), credenciales.password());
        if (ciclo1 == null) {
            institucionService.guardar("IESPP Juliaca", "JULI", "Av. Principal 123", null, null);
            var programa = programaEstudioService.crear("AST", "Educacion Astronomia Aplicada", null, 10);
            var plan = planEstudioService.crear(programa.getId(), "PA-1", "Plan astronomia", null, null);
            ciclo1 = cicloService.crear(plan.getId(), 1, "Ciclo I", 1);
            int orden = 1;
            for (Object[] c : new Object[][] {{"LECTURA Y ESCRITURA EN LA EDUCACION SUPERIOR", 3},
                    {"RESOLUCION DE PROBLEMAS MATEMATICOS I", 3}, {"DESARROLLO PERSONAL I", 5}}) {
                var curso = cursoService.crear("AST-I_CM0" + orden, (String) c[0], (Integer) c[1], null, null);
                planCursoService.asignar(plan.getId(), ciclo1.getId(), curso.getId(), orden++, true);
            }
            periodoAcademicoService.crear("2026-I", 2026, null, null, null);
        }
    }

    @Test
    void elPdfSeLeeSeClasificaYSoloSeGuardanLasHojasListas() throws Exception {
        File pdf = File.createTempFile("lote-", ".pdf");
        pdf.deleteOnExit();
        try (PDDocument doc = new PDDocument()) {
            hoja(doc, "76916587", "APAZA CONDORCALLO, Eynar", "15.45", 0);   // todo correcto
            hoja(doc, "70123456", "QUISPE MAMANI, Rosa", "15.45", 90);        // correcta pero escaneada de costado
            hoja(doc, "70999999", "FLORES TICONA, Luis", "17.00", 0);         // el promedio impreso no cuadra
            doc.addPage(new PDPage(PDRectangle.A4));                          // hoja en blanco
            doc.save(pdf);
        }

        List<HojaLeida> hojas = lector.leer(pdf, null);
        List<Propuesta> propuestas = resolutor.proponerTodos(hojas.stream().map(HojaLeida::reporte).toList());

        assertThat(propuestas).as("avisos: %s", propuestas.stream().map(Propuesta::avisos).toList())
                .extracting(Propuesta::estado)
                .containsExactly(Estado.LISTO, Estado.LISTO, Estado.REVISAR, Estado.REVISAR);
        assertThat(propuestas.get(0).promedioCalculado()).isBetween(15.45, 15.46);
        assertThat(propuestas.get(2).avisos()).anyMatch(a -> a.contains("promedio impreso"));

        // El usuario confirma: se guardan solo las listas.
        for (Propuesta p : propuestas) {
            if (p.estado() == Estado.LISTO) {
                resolutor.guardar(p);
            }
        }

        assertThat(estudianteRepository.findByDni("76916587")).isPresent();
        assertThat(estudianteRepository.findByDni("70123456")).isPresent();
        assertThat(estudianteRepository.findByDni("70999999")).isEmpty();   // la dudosa no se guardo
        for (String dni : List.of("76916587", "70123456")) {
            var estudiante = estudianteRepository.findByDni(dni).orElseThrow();
            var trayectoria = trayectoriaService.listarPorEstudiante(estudiante.getId()).get(0);
            var filas = registroAcademicoService.listarVigentesPorCiclo(trayectoria.getId(), ciclo1.getId());
            assertThat(filas).filteredOn(f -> f.registro() != null).hasSize(3);
            assertThat(registroAcademicoService.calcularPromedioCiclo(trayectoria.getId(), ciclo1.getId()).promedio())
                    .isBetween(15.45, 15.46);
        }
    }

    // ---------------------------------------------------------------- hoja de ejemplo

    private static void hoja(PDDocument doc, String matricula, String nombre, String promedio, int rotacion) throws IOException {
        PDPage pagina = new PDPage(PDRectangle.A4);
        pagina.setRotation(rotacion);
        doc.addPage(pagina);
        try (PDPageContentStream c = new PDPageContentStream(doc, pagina)) {
            texto(c, 12, 60, 55, "REPORTE DE CALIFICACIONES DE CURSOS Y MODULOS");
            texto(c, 10, 40, 90, "Programa de Estudios:");
            texto(c, 11, 270, 90, "EDUCACION ASTRONOMIA APLICADA");
            texto(c, 10, 40, 115, "Apellidos y Nombres del Estudiante:");
            texto(c, 11, 270, 115, nombre);
            texto(c, 10, 40, 140, "Periodo Academico:");
            texto(c, 11, 270, 140, "2026 - I");
            texto(c, 10, 40, 160, "Ciclo - Seccion:");
            texto(c, 11, 270, 160, "CICLO I");
            texto(c, 10, 40, 185, "Nro. de Matricula:");
            texto(c, 11, 270, 185, matricula);

            texto(c, 9, 40, 235, "N");
            texto(c, 9, 150, 235, "CURSOS");
            texto(c, 9, 300, 235, "COMPETENCIA");
            texto(c, 9, 400, 235, "DEL CURSO");
            texto(c, 9, 480, 235, "SISTEMA");
            fila(c, 280, "1", "LECTURA Y ESCRITURA EN LA EDUCACION SUPERIOR", "LOGRADO", "16");
            fila(c, 320, "2", "RESOLUCION DE PROBLEMAS MATEMATICOS I", "EN PROCESO", "14");
            fila(c, 360, "3", "DESARROLLO PERSONAL I", "LOGRADO", "16");
            texto(c, 9, 60, 420, "PROMEDIO PONDERADO DEL PERIODO ACADEMICO");
            texto(c, 10, 500, 420, promedio);
        }
    }

    private static void fila(PDPageContentStream c, float y, String nro, String curso, String situacion, String nota)
            throws IOException {
        texto(c, 9, 45, y, nro);
        texto(c, 9, 70, y, curso);
        texto(c, 8, 300, y, "Competencia 3");
        texto(c, 9, 405, y, situacion);
        texto(c, 10, 500, y, nota);
    }

    private static void texto(PDPageContentStream c, float tam, float x, float yDesdeArriba, String texto) throws IOException {
        c.beginText();
        c.setFont(PDType1Font.HELVETICA, tam);
        c.newLineAtOffset(x, ALTO - yDesdeArriba);
        c.showText(texto);
        c.endText();
    }
}
