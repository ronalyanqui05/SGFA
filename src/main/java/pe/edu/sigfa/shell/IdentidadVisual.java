package pe.edu.sigfa.shell;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.Image;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.institucion.domain.Institucion;
import pe.edu.sigfa.institucion.repository.InstitucionRepository;

/**
 * La identidad visual de la aplicacion: el logo de la institucion y los iconos de ventana que salen de el. Es la unica
 * fuente: el menu lateral, el login y el icono de TODAS las ventanas (barra de titulo, barra de tareas, cuadros de
 * dialogo) se enganchan a estas propiedades, asi que al cambiar el logo en "Configuracion de la institucion" cambian
 * todos a la vez, sin reiniciar. Sin logo configurado se usa un icono por defecto (una "S" sobre fondo azul).
 *
 * <p>Lee el logo directo del repositorio (sin exigir sesion) porque el login tambien lo muestra.</p>
 */
@Component
public class IdentidadVisual {

    /** Tamanos del icono de ventana: Windows elige el que mejor encaja en la barra de titulo, la de tareas y Alt+Tab. */
    private static final int[] TAMANOS = {16, 24, 32, 48, 64, 128, 256};

    private final InstitucionRepository institucionRepository;
    private final ObjectProperty<Image> logo = new SimpleObjectProperty<>();
    private final ObservableList<Image> iconos = FXCollections.observableArrayList();
    private final ObjectProperty<Image> fondoLogin = new SimpleObjectProperty<>();
    private final BooleanProperty fondoLoginClaro = new SimpleBooleanProperty(false);
    private final ObjectProperty<String> fondoLoginUrl = new SimpleObjectProperty<>();

    public IdentidadVisual(InstitucionRepository institucionRepository) {
        this.institucionRepository = institucionRepository;
    }

    /** El logo de la institucion, o null si no hay uno configurado (o el archivo ya no existe). */
    public ObjectProperty<Image> logoProperty() {
        return logo;
    }

    /**
     * El fondo del panel de marca del login ya con el velo de contraste aplicado, o null si la institucion no cargo uno
     * (se usa el fondo oscuro por defecto).
     */
    public ObjectProperty<Image> fondoLoginProperty() {
        return fondoLogin;
    }

    /**
     * La misma imagen (con velo) guardada como archivo temporal, como URL: el fondo del login se aplica por CSS porque
     * la hoja de estilos pisa cualquier fondo puesto por codigo ({@code setBackground}).
     */
    public ObjectProperty<String> fondoLoginUrlProperty() {
        return fondoLoginUrl;
    }

    /** true si el fondo (con su velo) es claro y por tanto las letras deben ser OSCURAS; false: letras blancas. */
    public BooleanProperty fondoLoginClaroProperty() {
        return fondoLoginClaro;
    }

    /** Los iconos de ventana (cuadrados, de 16 a 256 px); nunca vacia despues de {@link #recargar()}. */
    public ObservableList<Image> iconos() {
        return iconos;
    }

    /** Vuelve a leer el logo configurado y actualiza todo lo que esta enganchado. Se puede llamar desde cualquier hilo. */
    public void recargar() {
        if (Platform.isFxApplicationThread()) {
            aplicar();
        } else {
            Platform.runLater(this::aplicar);
        }
    }

    private void aplicar() {
        File archivo = archivoDelLogo();
        Image imagen = archivo == null ? null : new Image(archivo.toURI().toString());
        BufferedImage fuente = null;
        if (imagen != null && (imagen.isError() || imagen.getWidth() <= 0)) {
            imagen = null;
        }
        if (imagen != null) {
            try {
                fuente = ImageIO.read(archivo);
            } catch (IOException | RuntimeException e) {
                fuente = null;
            }
        }
        logo.set(imagen);
        List<Image> nuevos = new ArrayList<>();
        for (int lado : TAMANOS) {
            nuevos.add(icono(fuente, lado));
        }
        iconos.setAll(nuevos);
        aplicarFondoLogin();
    }

    private void aplicarFondoLogin() {
        File archivo = institucionRepository.findAll().stream().findFirst().map(Institucion::getFondoLoginPath)
                .filter(ruta -> ruta != null && !ruta.isBlank()).map(File::new).filter(File::isFile).orElse(null);
        BufferedImage fuente = null;
        if (archivo != null) {
            try {
                fuente = ImageIO.read(archivo);
            } catch (IOException | RuntimeException e) {
                fuente = null;
            }
        }
        if (fuente == null) {
            fondoLoginClaro.set(false);
            fondoLoginUrl.set(null);
            fondoLogin.set(null);
            return;
        }
        BufferedImage ajustada = limitarLado(fuente, 1600);
        boolean claro = esClara(ajustada);
        BufferedImage velada = conVelo(ajustada, claro);
        fondoLoginClaro.set(claro);
        fondoLoginUrl.set(guardarTemporal(velada));
        fondoLogin.set(SwingFXUtils.toFXImage(velada, null));
    }

    private static String guardarTemporal(BufferedImage imagen) {
        try {
            File archivo = File.createTempFile("sigfa-fondo-login-", ".png");   // nombre nuevo cada vez: evita la cache de CSS
            archivo.deleteOnExit();
            ImageIO.write(imagen, "png", archivo);
            return archivo.toURI().toString();
        } catch (IOException e) {
            return null;
        }
    }

    private static final float OPACIDAD_VELO = 0.55f;
    /** Luminancia relativa (lineal) a partir de la cual la foto se considera clara: 0.18 es el gris medio perceptual. */
    private static final double UMBRAL_CLARO = 0.18;

    /** Luminancia relativa media (0 negro .. 1 blanco) de la imagen, muestreando una rejilla. */
    static double luminanciaMedia(BufferedImage imagen) {
        int paso = Math.max(1, Math.min(imagen.getWidth(), imagen.getHeight()) / 64);
        double suma = 0;
        long n = 0;
        for (int y = 0; y < imagen.getHeight(); y += paso) {
            for (int x = 0; x < imagen.getWidth(); x += paso) {
                int argb = imagen.getRGB(x, y);
                double a = ((argb >>> 24) & 0xff) / 255.0;
                double r = lineal(((argb >> 16) & 0xff) / 255.0);
                double g = lineal(((argb >> 8) & 0xff) / 255.0);
                double b = lineal((argb & 0xff) / 255.0);
                double l = 0.2126 * r + 0.7152 * g + 0.0722 * b;
                suma += a * l + (1 - a);   // lo transparente se ve sobre blanco
                n++;
            }
        }
        return n == 0 ? 0 : suma / n;
    }

    private static double lineal(double c) {
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** Fondos claros -> letras oscuras (velo blanco); fondos oscuros -> letras blancas (velo oscuro). */
    static boolean esClara(BufferedImage imagen) {
        return luminanciaMedia(imagen) > UMBRAL_CLARO;
    }

    /** Dibuja el velo (blanco o azul muy oscuro, semitransparente) encima: asegura que el texto se lea con cualquier foto. */
    static BufferedImage conVelo(BufferedImage imagen, boolean claro) {
        BufferedImage salida = new BufferedImage(imagen.getWidth(), imagen.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = salida.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, salida.getWidth(), salida.getHeight());
        g.drawImage(imagen, 0, 0, null);
        g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, OPACIDAD_VELO));
        g.setColor(claro ? java.awt.Color.WHITE : new java.awt.Color(0x0b, 0x12, 0x20));
        g.fillRect(0, 0, salida.getWidth(), salida.getHeight());
        g.dispose();
        return salida;
    }

    private static BufferedImage limitarLado(BufferedImage origen, int maximo) {
        int mayor = Math.max(origen.getWidth(), origen.getHeight());
        if (mayor <= maximo) {
            return origen;
        }
        double e = (double) maximo / mayor;
        return reducir(origen, Math.max(1, (int) Math.round(origen.getWidth() * e)), Math.max(1, (int) Math.round(origen.getHeight() * e)));
    }

    private File archivoDelLogo() {
        return institucionRepository.findAll().stream().findFirst().map(Institucion::getLogoPath)
                .filter(ruta -> ruta != null && !ruta.isBlank()).map(File::new).filter(File::isFile).orElse(null);
    }

    /**
     * Un icono cuadrado de {@code lado} px: el logo centrado y sin deformarse sobre fondo transparente (los logos no
     * suelen ser cuadrados), o, si no hay logo, el icono por defecto.
     *
     * <p>Se dibuja con AWT ({@link BufferedImage}) y no con un {@code Canvas} de JavaFX a proposito: Windows ignora, como
     * icono de ventana, las imagenes obtenidas de un {@code snapshot} (la ventana se quedaba con el icono generico de
     * Java aunque la lista de iconos estuviera llena); las que vienen de un BufferedImage si se aplican.</p>
     */
    static Image icono(BufferedImage logo, int lado) {
        BufferedImage lienzo = new BufferedImage(lado, lado, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = lienzo.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        if (logo != null) {
            double escala = Math.min((double) lado / logo.getWidth(), (double) lado / logo.getHeight());
            int ancho = Math.max(1, (int) Math.round(logo.getWidth() * escala));
            int alto = Math.max(1, (int) Math.round(logo.getHeight() * escala));
            g.drawImage(reducir(logo, ancho, alto), (lado - ancho) / 2, (lado - alto) / 2, null);
        } else {
            g.setColor(new java.awt.Color(0x2f, 0x6f, 0xd6));
            g.fillRoundRect(0, 0, lado, lado, (int) (lado * 0.56), (int) (lado * 0.56));
            g.setColor(java.awt.Color.WHITE);
            java.awt.Font fuente = new java.awt.Font("Segoe UI", java.awt.Font.BOLD, Math.max(6, (int) (lado * 0.62)));
            g.setFont(fuente);
            java.awt.FontMetrics medidas = g.getFontMetrics();
            g.drawString("S", (lado - medidas.stringWidth("S")) / 2,
                    (lado - medidas.getHeight()) / 2 + medidas.getAscent());
        }
        g.dispose();
        return SwingFXUtils.toFXImage(lienzo, null);
    }

    /** Achica con calidad: de a mitades mientras sobre mas del doble y un ultimo paso bicubico (un solo salto grande sale dentado). */
    private static BufferedImage reducir(BufferedImage origen, int ancho, int alto) {
        BufferedImage actual = origen;
        int w = origen.getWidth();
        int h = origen.getHeight();
        while (w / 2 >= ancho && h / 2 >= alto) {
            w /= 2;
            h /= 2;
            actual = pasar(actual, w, h);
        }
        return actual.getWidth() == ancho && actual.getHeight() == alto ? actual : pasar(actual, ancho, alto);
    }

    private static BufferedImage pasar(BufferedImage origen, int ancho, int alto) {
        BufferedImage destino = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = destino.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(origen, 0, 0, ancho, alto, null);
        g.dispose();
        return destino;
    }
}
