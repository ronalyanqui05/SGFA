package pe.edu.sigfa.shell;

import javafx.scene.Parent;

/**
 * Contenedor dentro de la ventana principal donde se muestran las pantallas
 * (en vez de abrirlas en ventanas modales aparte). Lo implementa el dashboard.
 */
public interface VistaHost {

    /** Muestra {@code vista} en el area de contenido, guardando la actual para poder volver. */
    void mostrar(Parent vista, String titulo);

    /** Regresa a la vista anterior (o al inicio si no hay mas). */
    void volver();
}
