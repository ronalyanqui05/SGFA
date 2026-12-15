package pe.edu.sigfa.programa.ui;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.service.CursoService;
import pe.edu.sigfa.shell.Refrescable;

@Component
public class CursosTabController implements Refrescable {

    private final CursoService cursoService;

    @FXML
    private TableView<Curso> tabla;
    @FXML
    private TextField busquedaField;
    @FXML
    private Label conteoLabel;

    private final ObservableList<Curso> cursos = FXCollections.observableArrayList();
    private FilteredList<Curso> filtrados;
    @FXML
    private TableColumn<Curso, String> colCodigo;
    @FXML
    private TableColumn<Curso, String> colNombre;
    @FXML
    private TableColumn<Curso, String> colCreditos;
    @FXML
    private TableColumn<Curso, String> colHoras;
    @FXML
    private TableColumn<Curso, String> colTipo;
    @FXML
    private TableColumn<Curso, String> colEstado;

    public CursosTabController(CursoService cursoService) {
        this.cursoService = cursoService;
    }

    @FXML
    public void initialize() {
        colCodigo.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getCodigo()));
        colNombre.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getNombre()));
        colCreditos.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().getCreditos())));
        colHoras.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getHoras() == null ? "" : String.valueOf(d.getValue().getHoras())));
        colTipo.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getTipo() == null ? "" : d.getValue().getTipo()));
        colEstado.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().isActivo() ? "Activo" : "Inactivo"));
        filtrados = new FilteredList<>(cursos, c -> true);
        SortedList<Curso> ordenados = new SortedList<>(filtrados);
        ordenados.comparatorProperty().bind(tabla.comparatorProperty());
        tabla.setItems(ordenados);
        busquedaField.textProperty().addListener((obs, antes, ahora) -> aplicarFiltro());
        recargar();
    }

    private void recargar() {
        cursos.setAll(cursoService.listar());
        aplicarFiltro();
    }

    /** Filtra por todas las palabras escritas (en cualquier orden), sin distinguir mayusculas ni tildes. */
    private void aplicarFiltro() {
        String[] palabras = normalizar(busquedaField.getText()).split("\\s+");
        filtrados.setPredicate(c -> {
            String texto = normalizar(c.getCodigo() + " " + c.getNombre() + " " + (c.getTipo() == null ? "" : c.getTipo())
                    + " " + (c.isActivo() ? "activo" : "inactivo"));
            for (String p : palabras) {
                if (!p.isEmpty() && !texto.contains(p)) {
                    return false;
                }
            }
            return true;
        });
        conteoLabel.setText(filtrados.size() + " de " + cursos.size() + " cursos");
    }

    private static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase().strip();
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
        Curso seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un curso.");
            return;
        }
        mostrarFormulario(seleccionado);
    }

    @FXML
    public void onToggleActivo() {
        Curso seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un curso.");
            return;
        }
        cursoService.activarDesactivar(seleccionado.getId(), !seleccionado.isActivo());
        recargar();
    }

    private void mostrarFormulario(Curso existente) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(existente == null ? "Nuevo curso" : "Editar curso");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(16));

        TextField codigoField = new TextField();
        TextField nombreField = new TextField();
        TextField creditosField = new TextField();
        TextField horasField = new TextField();
        TextField tipoField = new TextField();

        if (existente != null) {
            codigoField.setText(existente.getCodigo());
            nombreField.setText(existente.getNombre());
            creditosField.setText(String.valueOf(existente.getCreditos()));
            horasField.setText(existente.getHoras() == null ? "" : String.valueOf(existente.getHoras()));
            tipoField.setText(existente.getTipo());
        }

        int fila = 0;
        grid.addRow(fila++, new Label("Codigo:"), codigoField);
        grid.addRow(fila++, new Label("Nombre:"), nombreField);
        grid.addRow(fila++, new Label("Creditos:"), creditosField);
        grid.addRow(fila++, new Label("Horas:"), horasField);
        grid.addRow(fila, new Label("Tipo:"), tipoField);

        dialog.getDialogPane().setContent(grid);

        dialog.showAndWait().filter(boton -> boton == ButtonType.OK).ifPresent(boton -> {
            try {
                int creditos = parseEntero(creditosField.getText(), "creditos");
                Integer horas = horasField.getText() == null || horasField.getText().isBlank()
                        ? null : parseEntero(horasField.getText(), "horas");
                String tipo = tipoField.getText() == null || tipoField.getText().isBlank()
                        ? null : tipoField.getText().trim();

                if (existente == null) {
                    cursoService.crear(codigoField.getText().trim(), nombreField.getText().trim(), creditos, horas, tipo);
                } else {
                    cursoService.editar(existente.getId(), codigoField.getText().trim(), nombreField.getText().trim(),
                            creditos, horas, tipo);
                }
                recargar();
            } catch (ValidacionException e) {
                mostrarAdvertencia(e.getMessage());
            }
        });
    }

    private int parseEntero(String texto, String campo) {
        try {
            return Integer.parseInt(texto.trim());
        } catch (NumberFormatException e) {
            throw new ValidacionException("Ingrese un numero valido para " + campo + ".");
        }
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
