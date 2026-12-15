package pe.edu.sigfa.programa.ui;

import java.util.List;

import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.util.StringConverter;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.shell.ComboBoxUtil;
import pe.edu.sigfa.shell.Refrescable;

@Component
public class CiclosTabController implements Refrescable {

    private final ProgramaEstudioService programaEstudioService;
    private final PlanEstudioService planEstudioService;
    private final CicloService cicloService;

    @FXML
    private ComboBox<ProgramaEstudio> programaCombo;
    @FXML
    private ComboBox<PlanEstudio> planCombo;
    @FXML
    private TableView<Ciclo> tabla;
    @FXML
    private TableColumn<Ciclo, String> colNumero;
    @FXML
    private TableColumn<Ciclo, String> colNombre;
    @FXML
    private TableColumn<Ciclo, String> colOrden;

    public CiclosTabController(ProgramaEstudioService programaEstudioService, PlanEstudioService planEstudioService,
                                CicloService cicloService) {
        this.programaEstudioService = programaEstudioService;
        this.planEstudioService = planEstudioService;
        this.cicloService = cicloService;
    }

    @FXML
    public void initialize() {
        programaCombo.setConverter(convertidor(p -> p.getCodigo() + " - " + p.getNombre()));
        planCombo.setConverter(convertidor(p -> p.getCodigo() + " - " + p.getNombre()));

        colNumero.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().getNumero())));
        colNombre.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getNombre()));
        colOrden.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().getOrden())));

        programaCombo.getItems().setAll(programaEstudioService.listar());
        programaCombo.valueProperty().addListener((obs, anterior, nuevo) -> recargarPlanes());
        planCombo.valueProperty().addListener((obs, anterior, nuevo) -> recargarCiclos());
        if (!programaCombo.getItems().isEmpty()) {
            programaCombo.getSelectionModel().selectFirst();
        }
    }

    private void recargarPlanes() {
        ProgramaEstudio programa = programaCombo.getValue();
        planCombo.getItems().setAll(programa == null ? List.of() : planEstudioService.listarPorPrograma(programa.getId()));
        if (!planCombo.getItems().isEmpty()) {
            planCombo.getSelectionModel().selectFirst();
        } else {
            recargarCiclos();
        }
    }

    private void recargarCiclos() {
        PlanEstudio plan = planCombo.getValue();
        tabla.getItems().setAll(plan == null ? List.of() : cicloService.listarPorPlan(plan.getId()));
    }

    /**
     * Se llama al entrar a esta pestana: puede haberse creado un Programa
     * o un Plan en otra pestana mientras esta ya estaba cargada. Recargar
     * el combo de arriba (programas) ya encadena, via los listeners de
     * valueProperty de abajo, el refresco de planes y ciclos.
     */
    @Override
    public void refrescarAlMostrar() {
        ComboBoxUtil.reemplazarPreservandoSeleccion(programaCombo, programaEstudioService.listar());
        recargarPlanes();
    }

    @FXML
    public void onNuevo() {
        if (planCombo.getValue() == null) {
            mostrarAdvertencia("Seleccione un plan de estudio primero.");
            return;
        }
        mostrarFormulario(null);
    }

    @FXML
    public void onEditar() {
        Ciclo seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un ciclo.");
            return;
        }
        mostrarFormulario(seleccionado);
    }

    @FXML
    public void onEliminar() {
        Ciclo seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un ciclo.");
            return;
        }
        Alert confirmacion = new Alert(Alert.AlertType.CONFIRMATION,
                "Esto eliminara el ciclo " + seleccionado.getNumero() + " - " + seleccionado.getNombre()
                        + " de forma permanente.\n\n¿Desea continuar?",
                ButtonType.YES, ButtonType.NO);
        confirmacion.setHeaderText("Eliminar ciclo");
        if (confirmacion.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
            return;
        }
        try {
            cicloService.eliminar(seleccionado.getId());
            recargarCiclos();
        } catch (ValidacionException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    private void mostrarFormulario(Ciclo existente) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(existente == null ? "Nuevo ciclo" : "Editar ciclo");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(16));

        TextField numeroField = new TextField();
        TextField nombreField = new TextField();
        TextField ordenField = new TextField();

        if (existente != null) {
            numeroField.setText(String.valueOf(existente.getNumero()));
            nombreField.setText(existente.getNombre());
            ordenField.setText(String.valueOf(existente.getOrden()));
        }

        int fila = 0;
        grid.addRow(fila++, new Label("Numero:"), numeroField);
        grid.addRow(fila++, new Label("Nombre:"), nombreField);
        grid.addRow(fila, new Label("Orden:"), ordenField);

        dialog.getDialogPane().setContent(grid);

        dialog.showAndWait().filter(boton -> boton == ButtonType.OK).ifPresent(boton -> {
            try {
                int numero = parseEntero(numeroField.getText());
                int orden = parseEntero(ordenField.getText());
                if (existente == null) {
                    cicloService.crear(planCombo.getValue().getId(), numero, nombreField.getText().trim(), orden);
                } else {
                    cicloService.editar(existente.getId(), numero, nombreField.getText().trim(), orden);
                }
                recargarCiclos();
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

    private <T> StringConverter<T> convertidor(java.util.function.Function<T, String> textoDe) {
        return new StringConverter<>() {
            @Override
            public String toString(T objeto) {
                return objeto == null ? "" : textoDe.apply(objeto);
            }

            @Override
            public T fromString(String s) {
                return null;
            }
        };
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
