package pe.edu.sigfa.periodo.ui;

import java.time.LocalDate;

import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.periodo.domain.EstadoPeriodoAcademico;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.shell.Refrescable;

@Component
public class PeriodosTabController implements Refrescable {

    private final PeriodoAcademicoService periodoAcademicoService;

    @FXML
    private TableView<PeriodoAcademico> tabla;
    @FXML
    private TableColumn<PeriodoAcademico, String> colNombre;
    @FXML
    private TableColumn<PeriodoAcademico, String> colAnio;
    @FXML
    private TableColumn<PeriodoAcademico, String> colTipo;
    @FXML
    private TableColumn<PeriodoAcademico, String> colFechas;
    @FXML
    private TableColumn<PeriodoAcademico, String> colEstado;

    public PeriodosTabController(PeriodoAcademicoService periodoAcademicoService) {
        this.periodoAcademicoService = periodoAcademicoService;
    }

    @FXML
    public void initialize() {
        colNombre.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getNombre()));
        colAnio.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().getAnio())));
        colTipo.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getTipo() == null ? "" : d.getValue().getTipo()));
        colFechas.setCellValueFactory(d -> new SimpleStringProperty(
                textoFecha(d.getValue().getFechaInicio()) + " - " + textoFecha(d.getValue().getFechaFin())));
        colEstado.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getEstado().name()));
        recargar();
    }

    private void recargar() {
        tabla.getItems().setAll(periodoAcademicoService.listar());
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
        PeriodoAcademico seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un periodo.");
            return;
        }
        mostrarFormulario(seleccionado);
    }

    @FXML
    public void onCerrar() {
        PeriodoAcademico seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un periodo.");
            return;
        }
        periodoAcademicoService.cambiarEstado(seleccionado.getId(), EstadoPeriodoAcademico.CERRADO);
        recargar();
    }

    private void mostrarFormulario(PeriodoAcademico existente) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(existente == null ? "Nuevo periodo academico" : "Editar periodo academico");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(16));

        TextField nombreField = new TextField();
        TextField anioField = new TextField();
        TextField tipoField = new TextField();
        DatePicker inicioPicker = new DatePicker();
        DatePicker finPicker = new DatePicker();

        if (existente != null) {
            nombreField.setText(existente.getNombre());
            anioField.setText(String.valueOf(existente.getAnio()));
            tipoField.setText(existente.getTipo());
            inicioPicker.setValue(existente.getFechaInicio());
            finPicker.setValue(existente.getFechaFin());
        }

        int fila = 0;
        grid.addRow(fila++, new Label("Nombre (ej. 2026-I):"), nombreField);
        grid.addRow(fila++, new Label("Anio:"), anioField);
        grid.addRow(fila++, new Label("Tipo:"), tipoField);
        grid.addRow(fila++, new Label("Fecha inicio:"), inicioPicker);
        grid.addRow(fila, new Label("Fecha fin:"), finPicker);

        dialog.getDialogPane().setContent(grid);

        dialog.showAndWait().filter(boton -> boton == ButtonType.OK).ifPresent(boton -> {
            try {
                int anio = parseEntero(anioField.getText());
                String tipo = tipoField.getText() == null || tipoField.getText().isBlank()
                        ? null : tipoField.getText().trim();
                LocalDate inicio = inicioPicker.getValue();
                LocalDate fin = finPicker.getValue();

                if (existente == null) {
                    periodoAcademicoService.crear(nombreField.getText().trim(), anio, tipo, inicio, fin);
                } else {
                    periodoAcademicoService.editar(existente.getId(), nombreField.getText().trim(), anio, tipo, inicio, fin);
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
            throw new ValidacionException("Ingrese un anio valido.");
        }
    }

    private String textoFecha(LocalDate fecha) {
        return fecha == null ? "?" : fecha.toString();
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
