package pe.edu.sigfa.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javafx.application.Platform;
import javafx.scene.Parent;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.shell.SpringFxmlLoaderFactory;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

/**
 * Carga de verdad (JavaFX + controlador de Spring) las pantallas de importacion: detecta al instante un fx:id sin campo,
 * un metodo onAction inexistente o una excepcion en {@code initialize()}, que de otro modo solo se verian al abrir la pantalla.
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PantallasOcrCargaTest {

    @BeforeAll
    static void baseAislada() throws IOException {
        System.setProperty("sigfa.home-dir", Files.createTempDirectory("sigfa-pantallas-test-home-").toString());
    }

    @Autowired
    private SpringFxmlLoaderFactory fxml;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;
    @Autowired
    private InstitucionService institucionService;

    private static AdminBootstrapResult.Credenciales credenciales;
    private static boolean javafxListo;

    @BeforeEach
    void preparar() {
        if (credenciales == null) {
            credenciales = adminBootstrapResult.consumir().orElseThrow();
        }
        authService.cerrarSesion();
        authService.autenticar(credenciales.username(), credenciales.password());
        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", "Av. Principal 123", null, null);
        }
        if (!javafxListo) {
            try {
                CompletableFuture<Void> arranque = new CompletableFuture<>();
                Platform.startup(() -> arranque.complete(null));
                arranque.get(20, TimeUnit.SECONDS);
            } catch (IllegalStateException yaIniciado) {
                // otra prueba ya lo inicio: sirve igual
            } catch (Exception | Error e) {
                Assumptions.abort("JavaFX no se pudo iniciar en este entorno: " + e);
            }
            javafxListo = true;
        }
    }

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

    private Parent cargar(String ruta) throws Exception {
        return enHiloFx(() -> {
            try {
                return fxml.create(ruta).load();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    void cargaLaPantallaDeImportacion() throws Exception {
        assertThat(cargar("/fxml/importacion/importacion.fxml")).isNotNull();
    }

    @Test
    void cargaLaPantallaDeUnReporte() throws Exception {
        assertThat(cargar("/fxml/ocr/importar-reporte.fxml")).isNotNull();
    }

    @Test
    void cargaLaPantallaDelLoteDePdf() throws Exception {
        assertThat(cargar("/fxml/ocr/importar-reportes-lote.fxml")).isNotNull();
    }

    @Test
    void cargaElCentroDeReportes() throws Exception {
        assertThat(cargar("/fxml/reporte/reportes.fxml")).isNotNull();
    }

    @Test
    void cargaElHistorialDeDocumentosEmitidos() throws Exception {
        assertThat(cargar("/fxml/reporte/documentos.fxml")).isNotNull();
    }

    @Test
    void cargaLaVistaPreviaDeLaFichaConElVisorNuevo() throws Exception {
        assertThat(cargar("/fxml/ficha/vista-previa-ficha.fxml")).isNotNull();
    }

    @Test
    void cargaLaVistaPreviaDeCualquierPdf() throws Exception {
        assertThat(cargar("/fxml/reporte/vista-previa-pdf.fxml")).isNotNull();
    }

    @Test
    void cargaElDashboardConElBotonDeReportes() throws Exception {
        assertThat(cargar("/fxml/dashboard/dashboard.fxml")).isNotNull();
    }

    @Test
    void cargaLaPantallaDelActaConsolidada() throws Exception {
        assertThat(cargar("/fxml/ocr/importar-acta.fxml")).isNotNull();
    }
}
