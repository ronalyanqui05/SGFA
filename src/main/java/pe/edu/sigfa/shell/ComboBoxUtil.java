package pe.edu.sigfa.shell;

import java.util.List;

import javafx.scene.control.ComboBox;

import pe.edu.sigfa.common.domain.IdentifiableEntity;

/**
 * Recarga los items de un ComboBox con una lista releida de la base de
 * datos, reintentando mantener la misma seleccion (comparando por id, no
 * por referencia -- las entidades JPA no sobreescriben equals/hashCode y
 * una consulta nueva siempre trae objetos Java distintos aunque sea la
 * misma fila).
 */
public final class ComboBoxUtil {

    private ComboBoxUtil() {
    }

    public static <T extends IdentifiableEntity> void reemplazarPreservandoSeleccion(ComboBox<T> combo, List<T> nuevosItems) {
        Long idSeleccionado = combo.getValue() == null ? null : combo.getValue().getId();
        combo.getItems().setAll(nuevosItems);
        if (idSeleccionado != null) {
            nuevosItems.stream()
                    .filter(item -> idSeleccionado.equals(item.getId()))
                    .findFirst()
                    .ifPresent(combo.getSelectionModel()::select);
        }
    }
}
