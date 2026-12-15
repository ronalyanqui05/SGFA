package pe.edu.sigfa.nota.ui;

import javafx.scene.control.TextField;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.util.converter.DefaultStringConverter;

/**
 * Celda de texto editable que confirma lo escrito cuando se pierde el foco (al hacer clic en otra celda o en "Guardar"),
 * no solo con Enter. Con la celda estandar, lo tipeado y no confirmado con Enter se descartaba sin avisar y la nota o la
 * observacion no llegaban a guardarse.
 */
public class CeldaTextoConfirmaAlPerderFoco<S> extends TextFieldTableCell<S, String> {

    private static final String MARCA = "confirmaAlPerderFoco";

    public CeldaTextoConfirmaAlPerderFoco() {
        super(new DefaultStringConverter());
    }

    @Override
    public void startEdit() {
        super.startEdit();
        if (getGraphic() instanceof TextField campo && campo.getProperties().putIfAbsent(MARCA, Boolean.TRUE) == null) {
            campo.focusedProperty().addListener((obs, teniaFoco, tieneFoco) -> {
                if (!tieneFoco && isEditing()) {
                    commitEdit(campo.getText());
                }
            });
        }
    }
}
