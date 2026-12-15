package pe.edu.sigfa.shell;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.collections.ListChangeListener;
import javafx.stage.PopupWindow;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.springframework.stereotype.Component;

/**
 * Centraliza el cambio de pantallas de la ventana principal (login <->
 * shell) y la apertura de pantallas dentro del dashboard, para que los
 * controllers FXML no dependan de la clase Application de JavaFX.
 */
@Component
public class NavigationService {

    /**
     * Hoja de estilos global (Fase 17): se registra aqui, de forma
     * centralizada, tanto para la ventana principal como para cada modal
     * -- asi todas las pantallas heredan la misma paleta/tipografia sin
     * que cada FXML tenga que declararla por su cuenta.
     */
    private static final String STYLESHEET = "/css/sigfa.css";

    private final SpringFxmlLoaderFactory fxmlLoaderFactory;
    private final ThemeService themeService;
    private final IdentidadVisual identidadVisual;
    private Stage stage;
    private VistaHost host;

    public NavigationService(SpringFxmlLoaderFactory fxmlLoaderFactory, ThemeService themeService,
                              IdentidadVisual identidadVisual) {
        this.fxmlLoaderFactory = fxmlLoaderFactory;
        this.themeService = themeService;
        this.identidadVisual = identidadVisual;
    }

    public void inicializar(Stage stage) {
        this.stage = stage;
        // El icono de la ventana principal sigue al logo de la institucion: si se cambia, se actualiza en el momento.
        identidadVisual.recargar();
        javafx.beans.binding.Bindings.bindContent(stage.getIcons(), identidadVisual.iconos());
        aplicarTemaATodasLasVentanas();
    }

    /**
     * Los dialogos (Alert, Dialog, ChoiceDialog...) sin ventana propietaria
     * no heredan la hoja de estilos de la ventana principal y saldrian con el
     * tema claro por defecto de JavaFX. Este listener les agrega
     * {@link #STYLESHEET} apenas se crean (los popups de ComboBox, calendario,
     * etc. ya heredan del propietario y se omiten).
     */
    private void aplicarTemaATodasLasVentanas() {
        String css = getClass().getResource(STYLESHEET).toExternalForm();
        Window.getWindows().addListener((ListChangeListener<Window>) cambio -> {
            while (cambio.next()) {
                for (Window ventana : cambio.getAddedSubList()) {
                    if (ventana instanceof PopupWindow || ventana.getScene() == null) {
                        continue;
                    }
                    // los cuadros de dialogo (Alert, etc.) llevan el mismo icono que la ventana principal
                    if (ventana instanceof Stage otra && otra != stage && otra.getIcons().isEmpty()) {
                        otra.getIcons().setAll(identidadVisual.iconos());
                    }
                    if (!ventana.getScene().getStylesheets().contains(css)) {
                        ventana.getScene().getStylesheets().add(css);
                    }
                    Parent raiz = ventana.getScene().getRoot();
                    themeService.aplicarA(raiz);
                    forzarRecalculoDeEstilos(raiz);
                }
            }
        });
    }

    public void mostrarLogin() {
        host = null;
        mostrarEnVentanaPrincipal("/fxml/auth/login.fxml");
    }

    public void mostrarPrincipal() {
        mostrarEnVentanaPrincipal("/fxml/dashboard/dashboard.fxml");
    }

    public void abrirVista(String fxmlPath, String titulo) {
        abrirVista(fxmlPath, titulo, controlador -> { });
    }

    /**
     * Carga la pantalla y la muestra dentro de la ventana principal (en el
     * {@link VistaHost} registrado por el dashboard), sin abrir ventanas
     * nuevas. Entrega el controller recien creado a {@code inicializador}
     * antes de mostrarla -- para pantallas que necesitan un dato inicial
     * (p.ej. que estudiante mostrar) que no viene del FXML. No bloquea.
     */
    public void abrirVista(String fxmlPath, String titulo, Consumer<Object> inicializador) {
        if (host == null) {
            throw new IllegalStateException("No hay un contenedor de vistas activo (dashboard no mostrado).");
        }
        try {
            FXMLLoader loader = fxmlLoaderFactory.create(fxmlPath);
            Parent root = loader.load();
            inicializador.accept(loader.getController());
            host.mostrar(root, titulo);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo cargar la vista " + fxmlPath, e);
        }
    }

    public void registrarHost(VistaHost host) {
        this.host = host;
    }

    private void mostrarEnVentanaPrincipal(String fxmlPath) {
        Parent root = cargar(fxmlPath);
        themeService.aplicarA(root);
        if (stage.getScene() == null) {
            Scene scene = new Scene(root, 1100, 700);
            scene.getStylesheets().add(getClass().getResource(STYLESHEET).toExternalForm());
            stage.setScene(scene);
        } else {
            stage.getScene().setRoot(root);
        }
        forzarRecalculoDeEstilos(root);
    }

    /**
     * JavaFX resuelve las propiedades CSS personalizadas (-sigfa-*) la
     * primera vez que un nodo recien cargado entra en escena; si eso pasa
     * ANTES de que la hoja de estilos termine de registrarse (muy comun al
     * crear la Scene y agregar el stylesheet en el mismo instante), esa
     * primera pasada falla en silencio (se ve en el log como "Could not
     * resolve ...") y el nodo queda sin fondo/borde para siempre, porque
     * nada vuelve a pedirle a JavaFX que reintente -- a menos que cambie
     * una pseudo-clase o una styleClass, cosa que NO pasa si el tema es
     * claro (agregar la clase "dark" al alternar a oscuro si fuerza un
     * reintento, por eso solo el modo oscuro se veia bien). Se corrige
     * pidiendole explicitamente a JavaFX que recalcule los estilos ya con
     * el stylesheet completo disponible.
     */
    private void forzarRecalculoDeEstilos(Parent raiz) {
        raiz.applyCss();
    }

    private Parent cargar(String fxmlPath) {
        try {
            return fxmlLoaderFactory.create(fxmlPath).load();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo cargar la vista " + fxmlPath, e);
        }
    }
}
