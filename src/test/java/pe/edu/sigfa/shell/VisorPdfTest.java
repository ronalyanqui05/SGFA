package pe.edu.sigfa.shell;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** El visor de PDF de JavaFX con JavaFX real: dibuja las paginas, pagina y hace zoom. */
class VisorPdfTest {

    @BeforeAll
    static void iniciarJavaFx() {
        try {
            CompletableFuture<Void> arranque = new CompletableFuture<>();
            Platform.startup(() -> arranque.complete(null));
            arranque.get(20, TimeUnit.SECONDS);
        } catch (IllegalStateException yaIniciado) {
            // otra prueba ya lo inicio
        } catch (Exception | Error e) {
            Assumptions.abort("JavaFX no se pudo iniciar en este entorno: " + e);
        }
    }

    private static <T> T enHiloFx(Supplier<T> accion) throws Exception {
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

    private static byte[] pdfDeTresPaginas() throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            for (int i = 1; i <= 3; i++) {
                PDPage pagina = new PDPage(PDRectangle.A4);
                doc.addPage(pagina);
                try (PDPageContentStream c = new PDPageContentStream(doc, pagina)) {
                    c.beginText();
                    c.setFont(PDType1Font.HELVETICA_BOLD, 40);
                    c.newLineAtOffset(80, 700);
                    c.showText("PAGINA " + i);
                    c.endText();
                }
            }
            doc.save(salida);
            return salida.toByteArray();
        }
    }

    /** Un visor dentro de una escena de 900x700 con el diseno ya calculado (sin mostrar ninguna ventana). */
    private static VisorPdf visorEnEscena() throws Exception {
        return enHiloFx(() -> {
            VisorPdf visor = new VisorPdf();
            Scene escena = new Scene(visor, 900, 700);
            escena.getRoot().applyCss();
            visor.layout();
            return visor;
        });
    }

    @SuppressWarnings("unchecked")
    private static List<StackPane> marcos(VisorPdf visor) {
        return (List<StackPane>) ReflectionTestUtils.getField(visor, "marcos");
    }

    /** Espera a que el hilo de dibujo termine de poner la imagen de cada pagina. */
    private static void esperarPaginas(VisorPdf visor, int cantidad) throws Exception {
        for (int i = 0; i < 100; i++) {
            Thread.sleep(100);
            boolean listas = enHiloFx(() -> marcos(visor).size() == cantidad && marcos(visor).stream()
                    .allMatch(m -> ((ImageView) m.getChildren().get(0)).getImage() != null));
            if (listas) {
                return;
            }
        }
        throw new AssertionError("el visor no termino de dibujar las " + cantidad + " paginas");
    }

    private static boolean tieneTintaOscura(ImageView vista) {
        var imagen = vista.getImage();
        var lector = imagen.getPixelReader();
        for (int y = 0; y < imagen.getHeight(); y += 2) {
            for (int x = 0; x < imagen.getWidth(); x += 2) {
                if (lector.getColor(x, y).getBrightness() < 0.3) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void dibujaTodasLasPaginasConSuContenido() throws Exception {
        VisorPdf visor = visorEnEscena();

        enHiloFx(() -> {
            try {
                visor.mostrar(pdfDeTresPaginas(), "prueba.pdf");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
        esperarPaginas(visor, 3);

        assertThat(enHiloFx(visor::paginas)).isEqualTo(3);
        assertThat(enHiloFx(visor::paginaActual)).isEqualTo(1);
        // las paginas no salen en blanco: se dibujo el texto "PAGINA n"
        assertThat(enHiloFx(() -> marcos(visor).stream().allMatch(m -> tieneTintaOscura((ImageView) m.getChildren().get(0))))).isTrue();
        // por defecto ajusta la pagina al ancho de la ventana (900 px menos los margenes)
        double zoom = enHiloFx(visor::zoom);
        assertThat(zoom).isBetween(0.5, 1.2);
        Label total = findTotal(visor);
        assertThat(enHiloFx(total::getText)).isEqualTo("de 3");
    }

    private static Label findTotal(VisorPdf visor) {
        return (Label) ReflectionTestUtils.getField(visor, "totalLabel");
    }

    @Test
    void acercarYAlejarCambianElTamanoDeLasPaginas() throws Exception {
        VisorPdf visor = visorEnEscena();
        enHiloFx(() -> {
            try {
                visor.mostrar(pdfDeTresPaginas(), "prueba.pdf");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
        esperarPaginas(visor, 3);
        double anchoInicial = enHiloFx(() -> marcos(visor).get(0).getPrefWidth());
        double zoomInicial = enHiloFx(visor::zoom);

        enHiloFx(() -> {
            visor.acercar();
            return null;
        });
        esperarPaginas(visor, 3);
        assertThat(enHiloFx(visor::zoom)).isGreaterThan(zoomInicial);
        assertThat(enHiloFx(() -> marcos(visor).get(0).getPrefWidth())).isGreaterThan(anchoInicial);

        enHiloFx(() -> {
            visor.aplicarModo("200%");
            return null;
        });
        esperarPaginas(visor, 3);
        assertThat(enHiloFx(visor::zoom)).isEqualTo(2.0);
        // A4 = 595 pt de ancho = 793 px a 96 ppp; a 200% son ~1587 px
        assertThat(enHiloFx(() -> marcos(visor).get(0).getPrefWidth())).isBetween(1580.0, 1595.0);

        enHiloFx(() -> {
            visor.alejar();
            return null;
        });
        esperarPaginas(visor, 3);
        assertThat(enHiloFx(visor::zoom)).isLessThan(2.0);

        enHiloFx(() -> {
            visor.aplicarModo("Ajustar al ancho");
            return null;
        });
        esperarPaginas(visor, 3);
        assertThat(enHiloFx(visor::zoom)).isBetween(0.5, 1.2);
    }

    @Test
    void irAUnaPaginaDesplazaYActualizaElNumero() throws Exception {
        VisorPdf visor = visorEnEscena();
        enHiloFx(() -> {
            try {
                visor.mostrar(pdfDeTresPaginas(), "prueba.pdf");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
        esperarPaginas(visor, 3);

        enHiloFx(() -> {
            visor.irAPagina(3);
            return null;
        });
        Thread.sleep(400);

        assertThat(enHiloFx(visor::paginaActual)).isEqualTo(3);
        enHiloFx(() -> {
            visor.irAPagina(99);   // fuera de rango: se queda en la ultima
            return null;
        });
        Thread.sleep(300);
        assertThat(enHiloFx(visor::paginaActual)).isEqualTo(3);
        enHiloFx(() -> {
            visor.irAPagina(1);
            return null;
        });
        Thread.sleep(400);
        assertThat(enHiloFx(visor::paginaActual)).isEqualTo(1);
    }

    @Test
    void liberarVaciaElVisor() throws Exception {
        VisorPdf visor = visorEnEscena();
        enHiloFx(() -> {
            try {
                visor.mostrar(pdfDeTresPaginas(), "prueba.pdf");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
        esperarPaginas(visor, 3);

        enHiloFx(() -> {
            visor.liberar();
            return null;
        });

        assertThat(enHiloFx(visor::paginas)).isZero();
        assertThat(enHiloFx(() -> findTotal(visor).getText())).isEqualTo("de 0");
    }
}
