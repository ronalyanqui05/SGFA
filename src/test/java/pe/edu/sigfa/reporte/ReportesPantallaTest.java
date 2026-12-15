package pe.edu.sigfa.reporte;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.util.ReflectionTestUtils;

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
import pe.edu.sigfa.reporte.ui.ReportesController;
import pe.edu.sigfa.shell.SpringFxmlLoaderFactory;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

/**
 * Maneja el Centro de reportes con JavaFX real (los combos, el boton Generar, la tabla): comprueba que los filtros
 * se habilitan segun el reporte, que cada reporte llena la tabla y que "Emitir version oficial" solo se habilita en
 * los reportes que se pueden emitir.
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReportesPantallaTest {

    @BeforeAll
    static void baseAislada() throws IOException {
        System.setProperty("sigfa.home-dir", Files.createTempDirectory("sigfa-pantalla-reportes-home-").toString());
    }

    @Autowired
    private SpringFxmlLoaderFactory fxml;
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
    private static boolean javafxListo;
    private static PlanEstudio plan;
    private static Ciclo ciclo1;
    private static PeriodoAcademico periodo;

    @BeforeEach
    void preparar() {
        if (credenciales == null) {
            credenciales = adminBootstrapResult.consumir().orElseThrow();
        }
        authService.cerrarSesion();
        authService.autenticar(credenciales.username(), credenciales.password());
        if (!javafxListo) {
            try {
                CompletableFuture<Void> arranque = new CompletableFuture<>();
                Platform.startup(() -> arranque.complete(null));
                arranque.get(20, TimeUnit.SECONDS);
            } catch (IllegalStateException yaIniciado) {
                // otra prueba ya lo inicio
            } catch (Exception | Error e) {
                Assumptions.abort("JavaFX no se pudo iniciar en este entorno: " + e);
            }
            javafxListo = true;
        }
        if (armado) {
            return;
        }
        institucionService.guardar("IESPP Juliaca", "JULI", null, null, null);
        var programa = programaEstudioService.crear("PNT", "Educacion Pantalla", null, 10);
        plan = planEstudioService.crear(programa.getId(), "PN-1", "Plan pantalla", null, null);
        ciclo1 = cicloService.crear(plan.getId(), 1, "Ciclo I", 1);
        int orden = 1;
        for (String nombre : List.of("ARTE", "BIOLOGIA")) {
            var curso = cursoService.crear("PNT-" + orden, nombre, 4, null, null);
            planCursoService.asignar(plan.getId(), ciclo1.getId(), curso.getId(), orden++, true);
        }
        periodo = periodoAcademicoService.crear("2050-I", 2050, null, null, null);
        estudiante("90000001", "ALVA", 16.0, 17.0);
        estudiante("90000002", "BENITES", 15.0, 8.0);
        estudiante("90000003", "CALLA", 15.0, 15.0);
        armado = true;
    }

    private void estudiante(String dni, String paterno, double... notas) {
        var e = estudianteService.crear(dni, dni, "Nombre", paterno, "X", null, null, null, null, null);
        var t = trayectoriaService.iniciar(e.getId(), plan.getPrograma().getId(), plan.getId(), null, "prueba");
        List<PlanCurso> cursos = planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo1.getId());
        List<ItemNota> items = new java.util.ArrayList<>();
        for (int i = 0; i < notas.length; i++) {
            Long situacion = situacionRepository.findByCodigo(EscalaLiteral.codigoPara(notas[i])).orElseThrow().getId();
            items.add(new ItemNota(cursos.get(i).getId(), notas[i], situacion, null));
        }
        registroAcademicoService.guardarMasivo(t.getId(), periodo.getId(), items);
    }

    // ---------------------------------------------------------------------------------------- utilidades

    private <T> T enHiloFx(Supplier<T> accion) throws Exception {
        CompletableFuture<T> resultado = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                resultado.complete(accion.get());
            } catch (Throwable t) {
                resultado.completeExceptionally(t);
            }
        });
        return resultado.get(30, TimeUnit.SECONDS);
    }

    @SuppressWarnings("unchecked")
    private static <T> T campo(Object controlador, String nombre) {
        return (T) ReflectionTestUtils.getField(controlador, nombre);
    }

    private ReportesController abrir() throws Exception {
        return enHiloFx(() -> {
            try {
                FXMLLoader loader = fxml.create("/fxml/reporte/reportes.fxml");
                loader.load();
                return loader.<ReportesController>getController();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** Elige un reporte por su posicion en el combo y los filtros del escenario, y pulsa Generar. */
    private void generar(ReportesController c, int reporte, String limite) throws Exception {
        enHiloFx(() -> {
            ComboBox<Object> reportes = campo(c, "reporteCombo");
            reportes.getSelectionModel().select(reporte);
            ComboBox<Object> programas = campo(c, "programaCombo");
            programas.getSelectionModel().select(programas.getItems().stream()
                    .filter(p -> ((pe.edu.sigfa.programa.domain.ProgramaEstudio) p).getCodigo().equals("PNT"))
                    .findFirst().orElseThrow());
            ComboBox<Object> periodos = campo(c, "periodoCombo");
            periodos.getSelectionModel().select(periodos.getItems().stream()
                    .filter(p -> ((PeriodoAcademico) p).getNombre().equals("2050-I")).findFirst().orElseThrow());
            TextField campoLimite = campo(c, "limiteField");
            campoLimite.setText(limite);
            Button generar = campo(c, "generarButton");
            generar.fire();
            return null;
        });
        for (int i = 0; i < 100; i++) {   // espera a que termine la tarea en segundo plano
            Thread.sleep(100);
            Button generar = campo(c, "generarButton");
            boolean libre = enHiloFx(() -> !generar.isDisabled());
            if (libre) {
                return;
            }
        }
    }

    private int filas(ReportesController c) throws Exception {
        TableView<?> tabla = campo(c, "tabla");
        return enHiloFx(() -> tabla.getItems().size());
    }

    private boolean deshabilitado(ReportesController c, String campo) throws Exception {
        javafx.scene.Node nodo = campo(c, campo);
        return enHiloFx(nodo::isDisable);
    }

    // ---------------------------------------------------------------------------------------- pruebas

    @Test
    void elActaSeGeneraYSePuedeEmitirComoOficial() throws Exception {
        ReportesController c = abrir();

        generar(c, 0, "");   // 0 = acta consolidada

        assertThat(filas(c)).isEqualTo(4);   // 3 estudiantes + la fila de promedio por curso
        assertThat(deshabilitado(c, "excelButton")).isFalse();
        assertThat(deshabilitado(c, "pdfButton")).isFalse();
        assertThat(deshabilitado(c, "oficialButton")).isFalse();
    }

    @Test
    void elOrdenDeMeritoMuestraSusOpcionesYSeGeneraConLimite() throws Exception {
        ReportesController c = abrir();
        enHiloFx(() -> {
            c.elegirOrdenMerito();
            return null;
        });
        javafx.scene.layout.HBox opciones = campo(c, "opcionesMeritoBox");
        assertThat(enHiloFx(opciones::isVisible)).isTrue();

        generar(c, 1, "");   // 1 = orden de merito, todos los puestos
        assertThat(filas(c)).isEqualTo(3);
        assertThat(deshabilitado(c, "oficialButton")).isFalse();

        generar(c, 1, "1");   // solo el puesto 1
        assertThat(filas(c)).isEqualTo(1);
    }

    @Test
    void elOrdenDeMeritoGeneralNoPideCicloNiPeriodo() throws Exception {
        ReportesController c = abrir();
        enHiloFx(() -> {
            c.elegirOrdenMerito();
            ComboBox<Object> ambito = campo(c, "ambitoCombo");
            ambito.getSelectionModel().select(2);   // general del plan (acumulado)
            return null;
        });

        assertThat(deshabilitado(c, "cicloCombo")).isTrue();
        assertThat(deshabilitado(c, "periodoCombo")).isTrue();
        generar(c, 1, "");
        assertThat(filas(c)).isEqualTo(3);
    }

    @Test
    void losReportesInternosNoSeEmitenComoOficiales() throws Exception {
        ReportesController c = abrir();

        generar(c, 2, "");   // 2 = cuadro de resultados por curso

        assertThat(filas(c)).isEqualTo(3);   // 2 cursos + total
        assertThat(deshabilitado(c, "excelButton")).isFalse();
        assertThat(deshabilitado(c, "oficialButton")).isTrue();
    }

    @Test
    void enPendientesElCicloSePuedeDejarEnTodos() throws Exception {
        ReportesController c = abrir();
        enHiloFx(() -> {
            ComboBox<Object> reportes = campo(c, "reporteCombo");
            reportes.getSelectionModel().select(5);   // 5 = pendientes de cargar
            return null;
        });
        CheckBox todos = campo(c, "todosCiclosCheck");

        assertThat(enHiloFx(todos::isVisible)).isTrue();
        enHiloFx(() -> {
            todos.setSelected(true);
            return null;
        });
        assertThat(deshabilitado(c, "cicloCombo")).isTrue();
    }
}
