package pe.edu.sigfa.programa.ui;

import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.shell.Refrescable;

@Component
public class ProgramasTabController implements Refrescable {

    private final ProgramaEstudioService programaEstudioService;

    @FXML
    private TableView<ProgramaEstudio> tabla;
    @FXML
    private TableColumn<ProgramaEstudio, String> colCodigo;
    @FXML
    private TableColumn<ProgramaEstudio, String> colNombre;
    @FXML
    private TableColumn<ProgramaEstudio, String> colDuracion;
    @FXML
    private TableColumn<ProgramaEstudio, String> colEstado;

    public ProgramasTabController(ProgramaEstudioService programaEstudioService) {
        this.programaEstudioService = programaEstudioService;
    }

    @FXML
    public void initialize() {
        colCodigo.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getCodigo()));
        colNombre.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getNombre()));
        colDuracion.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().getDuracionCiclos())));
        colEstado.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().isActivo() ? "Activo" : "Inactivo"));
        recargar();
    }

    private void recargar() {
        tabla.getItems().setAll(programaEstudioService.listar());
    }

    @Override
    public void refrescarAlMostrar() {
        recargar();
    }

    @FXML
    public void onNuevo() {
        mostrarFormulario(null);
    }

    @FXML
    public void onEditar() {
        ProgramaEstudio seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un programa.");
            return;
        }
        mostrarFormulario(seleccionado);
    }

    @FXML
    public void onToggleActivo() {
        ProgramaEstudio seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un programa.");
            return;
        }
        programaEstudioService.activarDesactivar(seleccionado.getId(), !seleccionado.isActivo());
        recargar();
    }

    private void mostrarFormulario(ProgramaEstudio existente) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(existente == null ? "Nuevo programa" : "Editar programa");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(16));

        TextField codigoField = new TextField();
        TextField nombreField = new TextField();
        TextArea descripcionField = new TextArea();
        descripcionField.setPrefRowCount(3);
        TextField duracionField = new TextField();

        if (existente != null) {
            codigoField.setText(existente.getCodigo());
            nombreField.setText(existente.getNombre());
            descripcionField.setText(existente.getDescripcion());
            duracionField.setText(String.valueOf(existente.getDuracionCiclos()));
        }

        int fila = 0;
        grid.addRow(fila++, new Label("Codigo:"), codigoField);
        grid.addRow(fila++, new Label("Nombre:"), nombreField);
        grid.addRow(fila++, new Label("Descripcion:"), descripcionField);
        grid.addRow(fila, new Label("Duracion (ciclos):"), duracionField);

        dialog.getDialogPane().setContent(grid);

        dialog.showAndWait().filter(boton -> boton == ButtonType.OK).ifPresent(boton -> {
            try {
                int duracion = parseEntero(duracionField.getText());
                if (existente == null) {
                    programaEstudioService.crear(codigoField.getText().trim(), nombreField.getText().trim(),
                            descripcionField.getText(), duracion);
                } else {
                    programaEstudioService.editar(existente.getId(), codigoField.getText().trim(),
                            nombreField.getText().trim(), descripcionField.getText(), duracion);
                }
                recargar();
            } catch (ValidacionException e) {
                mostrarAdvertencia(e.getMessage());
            }
        });
    }

    private int parseEntero(String texto) {
        try {
            return Integer.parseInt(texto.trim());
        } catch (NumberFormatException e) {
            throw new ValidacionException("Ingrese un numero valido.");
        }
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
