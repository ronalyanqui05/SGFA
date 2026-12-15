package pe.edu.sigfa.shell;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.value.ChangeListener;
import javafx.scene.Parent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Preferencia de tema claro/oscuro de TODA la aplicacion (no solo el
 * dashboard): un unico archivo "tema.txt" en el directorio de configuracion
 * del usuario (mismo directorio donde InstitucionService guarda el logo),
 * y una propiedad observable que cualquier pantalla puede escuchar.
 *
 * Mecanismo: "dark" es una styleClass que se agrega/quita del nodo raiz de
 * cada Scene. sigfa.css define la paleta clara en {@code .root} y la
 * sobreescribe en {@code .root.dark}; como las reglas de componentes
 * (boton, tabla, campos...) usan esos tokens, cambiar la clase alcanza para
 * re-pintar toda la ventana sin tocar cada control.
 */
@Component
public class ThemeService {

    private static final String CLASE_OSCURO = "dark";

    private final Path archivo;
    private final BooleanProperty oscuro = new SimpleBooleanProperty(false);

    public ThemeService(@Value("${sigfa.config-dir}") String configDir) {
        this.archivo = Path.of(configDir, "tema.txt");
        oscuro.set(leerPreferencia());
        oscuro.addListener((obs, antes, ahora) -> guardarPreferencia(ahora));
    }

    public BooleanProperty oscuroProperty() {
        return oscuro;
    }

    public boolean isOscuro() {
        return oscuro.get();
    }

    public void alternar() {
        oscuro.set(!oscuro.get());
    }

    /**
     * Aplica el tema actual al nodo raiz de una pantalla y lo mantiene
     * sincronizado mientras el usuario alterna el tema (login, dashboard,
     * y cualquier dialogo/ventana nueva que NavigationService abra).
     */
    public void aplicarA(Parent raiz) {
        if (!raiz.getStyleClass().contains("sigfa-themed")) {
            raiz.getStyleClass().add("sigfa-themed");
        }
        actualizarClase(raiz, oscuro.get());
        ChangeListener<Boolean> listener = (obs, antes, ahora) -> actualizarClase(raiz, ahora);
        oscuro.addListener(listener);
        // Si la ventana se cierra y el nodo se descarta, no hace falta quitar
        // el listener explicitamente: el nodo (y el listener con el) quedan
        // elegibles para recoleccion de basura en cuanto nadie mas lo referencia.
    }

    private void actualizarClase(Parent raiz, boolean activarOscuro) {
        if (activarOscuro) {
            if (!raiz.getStyleClass().contains(CLASE_OSCURO)) {
                raiz.getStyleClass().add(CLASE_OSCURO);
            }
        } else {
            raiz.getStyleClass().remove(CLASE_OSCURO);
        }
    }

    private boolean leerPreferencia() {
        if (!Files.exists(archivo)) {
            return false;
        }
        try {
            return "dark".equals(Files.readString(archivo, StandardCharsets.UTF_8).strip());
        } catch (IOException e) {
            return false;
        }
    }

    private void guardarPreferencia(boolean activarOscuro) {
        try {
            Files.writeString(archivo, activarOscuro ? "dark" : "light", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo guardar la preferencia de tema en " + archivo, e);
        }
    }
}
