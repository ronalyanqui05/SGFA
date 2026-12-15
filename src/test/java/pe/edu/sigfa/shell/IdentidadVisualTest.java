package pe.edu.sigfa.shell;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.control.Label;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javax.imageio.ImageIO;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.util.ReflectionTestUtils;

import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

/**
 * El logo de la institucion en la identidad visual de la app: iconos de ventana cuadrados, el menu lateral, el login y
 * que todo se actualice en el momento al cambiar el logo. Se ejecuta con JavaFX real (no se muestra ninguna ventana).
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class IdentidadVisualTest {

    @BeforeAll
    static void baseAislada() throws IOException {
        System.setProperty("sigfa.home-dir", Files.createTempDirectory("sigfa-identidad-test-home-").toString());
    }

    @Autowired
    private IdentidadVisual identidad;
    @Autowired
    private NavigationService navigationService;
    @Autowired
    private SpringFxmlLoaderFactory fxml;
    @Autowired
    private InstitucionService institucionService;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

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
            institucionService.guardar("IESPP Juliaca", "JULI", null, null, null);
        }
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

    /** Un logo rectangular (200 x 100) de un solo color, para comprobar que los iconos no lo deforman. */
    private static Path fondo(Color color, int ancho, int alto) throws IOException {
        BufferedImage img = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, ancho, alto);
        g.dispose();
        Path archivo = Files.createTempFile("fondo-prueba-", ".png");
        ImageIO.write(img, "png", archivo.toFile());
        return archivo;
    }

    @Test
    void fondoClaroPideLetrasOscurasYFondoOscuroLetrasBlancas() throws Exception {
        institucionService.actualizarFondoLogin(fondo(new Color(245, 245, 235), 1280, 720));
        enHiloFx(() -> { identidad.recargar(); return null; });
        assertThat(identidad.fondoLoginProperty().get()).isNotNull();
        assertThat(identidad.fondoLoginClaroProperty().get()).as("foto clara -> letras oscuras").isTrue();

        institucionService.actualizarFondoLogin(fondo(new Color(20, 30, 60), 1280, 720));
        enHiloFx(() -> { identidad.recargar(); return null; });
        assertThat(identidad.fondoLoginClaroProperty().get()).as("foto oscura -> letras blancas").isFalse();

        // un gris medio-claro (el caso dudoso) tambien queda con contraste: el velo lo empuja al lado correcto
        var medio = fondoCalculado(new Color(140, 140, 140));
        assertThat(IdentidadVisual.esClara(medio)).isTrue();
        var conVelo = IdentidadVisual.conVelo(medio, true);
        assertThat(IdentidadVisual.luminanciaMedia(conVelo)).isGreaterThan(0.5);
    }

    private static BufferedImage fondoCalculado(Color color) {
        BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, 100, 100);
        g.dispose();
        return img;
    }

    @Test
    void sinFondoSeUsaElPorDefectoYSeValidaLaImagen() throws Exception {
        institucionService.actualizarFondoLogin(fondo(Color.DARK_GRAY, 800, 600));
        institucionService.quitarFondoLogin();
        enHiloFx(() -> { identidad.recargar(); return null; });
        assertThat(identidad.fondoLoginProperty().get()).isNull();
        assertThat(identidad.fondoLoginClaroProperty().get()).isFalse();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> institucionService.actualizarFondoLogin(fondo(Color.RED, 200, 100)))
                .hasMessageContaining("muy chica");
        Path noImagen = Files.createTempFile("falso-", ".png");
        Files.writeString(noImagen, "esto no es una imagen");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> institucionService.actualizarFondoLogin(noImagen))
                .hasMessageContaining("no es una imagen");
    }

    @Test
    void elLoginMuestraElFondoYCambiaElColorDeLasLetras() throws Exception {
        institucionService.actualizarFondoLogin(fondo(new Color(250, 250, 250), 1280, 720));
        enHiloFx(() -> { identidad.recargar(); return null; });
        javafx.scene.layout.VBox panel = enHiloFx(() -> {
            try {
                javafx.fxml.FXMLLoader loader = fxml.create("/fxml/auth/login.fxml");
                javafx.scene.Parent raiz = loader.load();
                return (javafx.scene.layout.VBox) raiz.lookup(".login-brand-panel");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(panel.getStyle()).contains("-fx-background-image").contains("sigfa-fondo-login-");
        assertThat(panel.getStyleClass()).contains("con-fondo", "fondo-claro");

        institucionService.quitarFondoLogin();
        enHiloFx(() -> { identidad.recargar(); return null; });
        assertThat(panel.getStyle()).as("al quitarlo vuelve al color por defecto").isEmpty();
        assertThat(panel.getStyleClass()).doesNotContain("con-fondo", "fondo-claro");
    }

    private static Path logo(Color color) throws IOException {
        BufferedImage img = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, 200, 100);
        g.dispose();
        Path archivo = Files.createTempFile("logo-prueba-", ".png");
        ImageIO.write(img, "png", archivo.toFile());
        return archivo;
    }

    private static int rgb(Image imagen, int x, int y) {
        return imagen.getPixelReader().getArgb(x, y);
    }

    @Test
    void sinLogoLaAppTieneUnIconoPorDefectoCuadrado() throws Exception {
        enHiloFx(() -> {
            identidad.recargar();
            return null;
        });

        assertThat(enHiloFx(() -> identidad.logoProperty().get())).isNull();
        var iconos = enHiloFx(() -> List.copyOf(identidad.iconos()));
        assertThat(iconos).hasSize(7);
        assertThat(iconos).extracting(i -> (int) i.getWidth()).containsExactly(16, 24, 32, 48, 64, 128, 256);
        assertThat(iconos).allSatisfy(i -> assertThat(i.getHeight()).isEqualTo(i.getWidth()));
        // el icono por defecto es azul (no transparente) en el centro de la esquina superior izquierda de su recuadro
        Image grande = iconos.get(6);
        assertThat((rgb(grande, 128, 20) >>> 24) & 0xFF).isEqualTo(255);
    }

    private static class List {
        static <T> java.util.List<T> copyOf(java.util.Collection<T> c) {
            return java.util.List.copyOf(c);
        }
    }

    @Test
    void conLogoLosIconosSonCuadradosYNoDeformanElLogo() throws Exception {
        institucionService.actualizarLogo(logo(Color.RED));
        enHiloFx(() -> {
            identidad.recargar();
            return null;
        });

        Image logo = enHiloFx(() -> identidad.logoProperty().get());
        assertThat(logo).isNotNull();
        assertThat((int) logo.getWidth()).isEqualTo(200);
        Image grande = enHiloFx(() -> identidad.iconos().get(6));
        assertThat((int) grande.getWidth()).isEqualTo(256);
        assertThat((int) grande.getHeight()).isEqualTo(256);
        // 200x100 centrado en 256x256: el centro es rojo y la franja de arriba (fuera del logo) es transparente
        assertThat(rgb(grande, 128, 128) & 0x00FFFFFF).isEqualTo(0xFF0000);
        assertThat((rgb(grande, 128, 10) >>> 24) & 0xFF).isZero();
    }

    @Test
    void laVentanaPrincipalSigueAlLogoYSeActualizaAlCambiarlo() throws Exception {
        institucionService.actualizarLogo(logo(Color.RED));
        Stage ventana = enHiloFx(() -> {
            Stage s = new Stage();
            navigationService.inicializar(s);
            return s;
        });
        assertThat(enHiloFx(() -> ventana.getIcons().size())).isEqualTo(7);
        int antes = enHiloFx(() -> rgb(ventana.getIcons().get(6), 128, 128) & 0x00FFFFFF);
        assertThat(antes).isEqualTo(0xFF0000);

        // se cambia el logo desde "Configuracion de la institucion": la ventana ya abierta lo toma sin reiniciar
        institucionService.actualizarLogo(logo(Color.BLUE));
        enHiloFx(() -> {
            identidad.recargar();
            return null;
        });

        assertThat(enHiloFx(() -> ventana.getIcons().size())).isEqualTo(7);
        assertThat(enHiloFx(() -> rgb(ventana.getIcons().get(6), 128, 128) & 0x00FFFFFF)).isEqualTo(0x0000FF);
    }

    /** Las dos funciones de user32.dll que hacen falta, declaradas a mano (jna-platform no esta en el proyecto). */
    private interface User32 extends com.sun.jna.Library {
        User32 INSTANCE = Native.load("user32", User32.class);

        Pointer FindWindowW(WString clase, WString titulo);

        long SendMessageW(Pointer ventana, int mensaje, long wParam, long lParam);
    }

    /**
     * Le pregunta a WINDOWS si la ventana tiene el icono asignado (mensaje WM_GETICON): que la lista de iconos de JavaFX
     * este llena no basta -- Windows ignoraba las imagenes sacadas de un {@code Canvas.snapshot} y la ventana se quedaba
     * con el icono generico de Java.
     */
    private boolean windowsLeAsignoIcono(String titulo) throws Exception {
        for (int intento = 0; intento < 20; intento++) {
            Pointer ventana = User32.INSTANCE.FindWindowW(null, new WString(titulo));
            if (ventana != null) {
                long pequeno = User32.INSTANCE.SendMessageW(ventana, 0x007F, 0, 0);   // WM_GETICON, ICON_SMALL
                long grande = User32.INSTANCE.SendMessageW(ventana, 0x007F, 1, 0);    // WM_GETICON, ICON_BIG
                return pequeno != 0 && grande != 0;
            }
            Thread.sleep(250);
        }
        throw new AssertionError("Windows no encontro la ventana \"" + titulo + "\"");
    }

    @Test
    void windowsRealmenteMuestraElLogoComoIconoDeLaVentana() throws Exception {
        Assumptions.assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"), "Solo en Windows");
        institucionService.actualizarLogo(logo(Color.RED));
        enHiloFx(() -> {
            Platform.setImplicitExit(false);
            identidad.recargar();
            return null;
        });
        String titulo = "SIGFA-ICONO-" + System.nanoTime();
        Stage ventana = enHiloFx(() -> {
            Stage s = new Stage();
            navigationService.inicializar(s);   // la cadena real: IdentidadVisual -> bindContent -> ventana
            s.setTitle(titulo);
            s.setScene(new Scene(new StackPane(), 300, 100));
            s.show();
            return s;
        });
        try {
            assertThat(windowsLeAsignoIcono(titulo)).isTrue();
        } finally {
            enHiloFx(() -> {
                ventana.close();
                return null;
            });
        }
    }

    @Test
    void tambienElIconoPorDefectoSinLogoLoAsignaWindows() throws Exception {
        Assumptions.assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"), "Solo en Windows");
        String titulo = "SIGFA-ICONO-DEFECTO-" + System.nanoTime();
        Stage ventana = enHiloFx(() -> {
            Platform.setImplicitExit(false);
            Stage s = new Stage();
            s.getIcons().setAll(IdentidadVisual.icono(null, 16), IdentidadVisual.icono(null, 32), IdentidadVisual.icono(null, 256));
            s.setTitle(titulo);
            s.setScene(new Scene(new StackPane(), 300, 100));
            s.show();
            return s;
        });
        try {
            assertThat(windowsLeAsignoIcono(titulo)).isTrue();
        } finally {
            enHiloFx(() -> {
                ventana.close();
                return null;
            });
        }
    }

    private Object cargar(String ruta) throws Exception {
        return enHiloFx(() -> {
            try {
                FXMLLoader loader = fxml.create(ruta);
                loader.load();
                return loader.getController();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    void elMenuLateralMuestraElLogoDeLaInstitucion() throws Exception {
        institucionService.actualizarLogo(logo(Color.RED));
        enHiloFx(() -> {
            identidad.recargar();
            return null;
        });

        Object dashboard = cargar("/fxml/dashboard/dashboard.fxml");

        ImageView imagen = (ImageView) ReflectionTestUtils.getField(dashboard, "marcaImagen");
        Label letra = (Label) ReflectionTestUtils.getField(dashboard, "marcaLetra");
        assertThat(enHiloFx(imagen::isVisible)).isTrue();
        assertThat(enHiloFx(() -> imagen.getImage() != null)).isTrue();
        assertThat(enHiloFx(letra::isVisible)).isFalse();

        // y si luego se cambia el logo con el menu ya abierto, se actualiza solo
        institucionService.actualizarLogo(logo(Color.BLUE));
        enHiloFx(() -> {
            identidad.recargar();
            return null;
        });
        assertThat(enHiloFx(() -> rgb(imagen.getImage(), 100, 50) & 0x00FFFFFF)).isEqualTo(0x0000FF);
    }

    @Test
    void elLoginMuestraElLogoDeLaInstitucion() throws Exception {
        institucionService.actualizarLogo(logo(Color.RED));
        enHiloFx(() -> {
            identidad.recargar();
            return null;
        });

        Object login = cargar("/fxml/auth/login.fxml");

        ImageView imagen = (ImageView) ReflectionTestUtils.getField(login, "logoLogin");
        assertThat(enHiloFx(imagen::isVisible)).isTrue();
        assertThat(enHiloFx(() -> imagen.getImage() != null)).isTrue();
    }
}
