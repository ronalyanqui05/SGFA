package pe.edu.sigfa.programa.ui;

import java.time.LocalDate;
import java.util.List;

import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.util.StringConverter;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.programa.domain.EstadoPlanEstudio;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.shell.ComboBoxUtil;
import pe.edu.sigfa.shell.Refrescable;

@Component
public class PlanesTabController implements Refrescable {

    private final ProgramaEstudioService programaEstudioService;
    private final PlanEstudioService planEstudioService;

    @FXML
    private ComboBox<ProgramaEstudio> programaCombo;
    @FXML
    private TableView<PlanEstudio> tabla;
    @FXML
    private TableColumn<PlanEstudio, String> colCodigo;
    @FXML
    private TableColumn<PlanEstudio, String> colNombre;
    @FXML
    private TableColumn<PlanEstudio, String> colFechas;
    @FXML
    private TableColumn<PlanEstudio, String> colEstado;

    public PlanesTabController(ProgramaEstudioService programaEstudioService, PlanEstudioService planEstudioService) {
        this.programaEstudioService = programaEstudioService;
        this.planEstudioService = planEstudioService;
    }

    @FXML
    public void initialize() {
        programaCombo.setConverter(convertidorPrograma());
        colCodigo.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getCodigo()));
        colNombre.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getNombre()));
        colFechas.setCellValueFactory(d -> new SimpleStringProperty(
                textoFecha(d.getValue().getFechaInicio()) + " - " + textoFecha(d.getValue().getFechaFin())));
        colEstado.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getEstado().name()));

        programaCombo.getItems().setAll(programaEstudioService.listar());
        programaCombo.valueProperty().addListener((obs, anterior, nuevo) -> recargar());
        if (!programaCombo.getItems().isEmpty()) {
            programaCombo.getSelectionModel().selectFirst();
        }
    }

    private void recargar() {
        ProgramaEstudio programa = programaCombo.getValue();
        tabla.getItems().setAll(programa == null ? List.of() : planEstudioService.listarPorPrograma(programa.getId()));
    }

    /**
     * Se llama al entrar a esta pestana: un Programa pudo haberse creado
     * desde la pestana "Programas" mientras esta ya estaba cargada.
     */
    @Override
    public void refrescarAlMostrar() {
        ComboBoxUtil.reemplazarPreservandoSeleccion(programaCombo, programaEstudioService.listar());
        recargar();
    }

    @FXML
    public void onNuevo() {
        if (programaCombo.getValue() == null) {
            mostrarAdvertencia("Seleccione un programa primero.");
            return;
        }
        mostrarFormulario(null);
    }

    @FXML
    public void onEditar() {
        PlanEstudio seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un plan.");
            return;
        }
        mostrarFormulario(seleccionado);
    }

    @FXML
    public void onCerrar() {
        PlanEstudio seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un plan.");
            return;
        }
        planEstudioService.cambiarEstado(seleccionado.getId(), EstadoPlanEstudio.CERRADO);
        recargar();
    }

    /**
     * Reabre un plan Cerrado (o Inactivo) a Activo -- para cuando se cerro
     * por error, o para seguir registrando notas antiguas/historicas
     * despues de haberlo cerrado por adelantado.
     */
    @FXML
    public void onAbrir() {
        PlanEstudio seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un plan.");
            return;
        }
        planEstudioService.cambiarEstado(seleccionado.getId(), EstadoPlanEstudio.ACTIVO);
        recargar();
    }

    @FXML
    public void onEliminar() {
        PlanEstudio seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un plan.");
            return;
        }
        Alert confirmacion = new Alert(Alert.AlertType.CONFIRMATION,
                "Esto eliminara el plan '" + seleccionado.getCodigo() + " - " + seleccionado.getNombre()
                        + "' de forma permanente.\n\n¿Desea continuar?",
                ButtonType.YES, ButtonType.NO);
        confirmacion.setHeaderText("Eliminar plan de estudio");
        if (confirmacion.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
            return;
        }
        try {
            planEstudioService.eliminar(seleccionado.getId());
            recargar();
        } catch (ValidacionException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    private void mostrarFormulario(PlanEstudio existente) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(existente == null ? "Nuevo plan de estudio" : "Editar plan de estudio");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(16));

        TextField codigoField = new TextField();
        TextField nombreField = new TextField();
        DatePicker inicioPicker = new DatePicker();
        DatePicker finPicker = new DatePicker();

        if (existente != null) {
            codigoField.setText(existente.getCodigo());
            nombreField.setText(existente.getNombre());
            inicioPicker.setValue(existente.getFechaInicio());
            finPicker.setValue(existente.getFechaFin());
        }

        int fila = 0;
        grid.addRow(fila++, new Label("Codigo:"), codigoField);
        grid.addRow(fila++, new Label("Nombre:"), nombreField);
        grid.addRow(fila++, new Label("Fecha inicio:"), inicioPicker);
        grid.addRow(fila, new Label("Fecha fin:"), finPicker);

        dialog.getDialogPane().setContent(grid);

        dialog.showAndWait().filter(boton -> boton == ButtonType.OK).ifPresent(boton -> {
            try {
                LocalDate inicio = inicioPicker.getValue();
                LocalDate fin = finPicker.getValue();
                if (existente == null) {
                    planEstudioService.crear(programaCombo.getValue().getId(), codigoField.getText().trim(),
                            nombreField.getText().trim(), inicio, fin);
                } else {
                    planEstudioService.editar(existente.getId(), codigoField.getText().trim(),
                            nombreField.getText().trim(), inicio, fin);
                }
                recargar();
            } catch (ValidacionException e) {
                mostrarAdvertencia(e.getMessage());
            }
        });
    }

    private StringConverter<ProgramaEstudio> convertidorPrograma() {
        return new StringConverter<>() {
            @Override
            public String toString(ProgramaEstudio programa) {
                return programa == null ? "" : programa.getCodigo() + " - " + programa.getNombre();
            }

            @Override
            public ProgramaEstudio fromString(String s) {
                return null;
            }
        };
    }

    private String textoFecha(LocalDate fecha) {
        return fecha == null ? "?" : fecha.toString();
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
