package pe.edu.sigfa.usuario.ui;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.GridPane;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.service.SesionActual;
import pe.edu.sigfa.usuario.service.UsuarioService;

@Component
public class UsuariosController {

    private final UsuarioService usuarioService;
    private final SesionActual sesionActual;

    @FXML
    private TableView<Usuario> tabla;
    @FXML
    private TableColumn<Usuario, String> colUsername;
    @FXML
    private TableColumn<Usuario, String> colNombres;
    @FXML
    private TableColumn<Usuario, String> colRol;
    @FXML
    private TableColumn<Usuario, String> colEstado;

    public UsuariosController(UsuarioService usuarioService, SesionActual sesionActual) {
        this.usuarioService = usuarioService;
        this.sesionActual = sesionActual;
    }

    @FXML
    public void initialize() {
        colUsername.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getUsername()));
        colNombres.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getNombres()));
        colRol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getRol().name()));
        colEstado.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().isActivo() ? "Activo" : "Inactivo"));
        recargar();
    }

    private void recargar() {
        tabla.getItems().setAll(usuarioService.listar());
    }

    @FXML
    public void onNuevo() {
        mostrarFormulario(null);
    }

    @FXML
    public void onEditar() {
        Usuario seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un usuario.");
            return;
        }
        mostrarFormulario(seleccionado);
    }

    @FXML
    public void onToggleActivo() {
        Usuario seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un usuario.");
            return;
        }
        boolean esElMismoUsuarioEnSesion = sesionActual.obtenerUsuarioActual()
                .map(actual -> actual.getId().equals(seleccionado.getId()))
                .orElse(false);
        if (esElMismoUsuarioEnSesion) {
            mostrarAdvertencia("No puede activar/desactivar su propio usuario.");
            return;
        }
        usuarioService.activarDesactivar(seleccionado.getId(), !seleccionado.isActivo());
        recargar();
    }

    @FXML
    public void onCambiarPassword() {
        Usuario seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un usuario.");
            return;
        }
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Cambiar contrasena");
        dialog.setHeaderText("Nueva contrasena para " + seleccionado.getUsername());
        dialog.setContentText("Contrasena (minimo 8 caracteres):");
        dialog.showAndWait().ifPresent(nueva -> {
            try {
                usuarioService.cambiarPassword(seleccionado.getId(), nueva);
                mostrarInfo("Contrasena actualizada.");
            } catch (ValidacionException e) {
                mostrarAdvertencia(e.getMessage());
            }
        });
    }

    @FXML
    public void onCerrar() {
        tabla.fireEvent(new CerrarVistaEvent());
    }

    private void mostrarFormulario(Usuario existente) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(existente == null ? "Nuevo usuario" : "Editar usuario");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(16));

        TextField usernameField = new TextField();
        TextField nombresField = new TextField();
        ComboBox<RolUsuario> rolCombo = new ComboBox<>(FXCollections.observableArrayList(RolUsuario.values()));
        PasswordField passwordField = new PasswordField();

        if (existente != null) {
            usernameField.setText(existente.getUsername());
            usernameField.setDisable(true);
            nombresField.setText(existente.getNombres());
            rolCombo.setValue(existente.getRol());
        } else {
            rolCombo.setValue(RolUsuario.OPERADOR);
        }

        int fila = 0;
        grid.addRow(fila++, new Label("Usuario:"), usernameField);
        grid.addRow(fila++, new Label("Nombres:"), nombresField);
        grid.addRow(fila++, new Label("Rol:"), rolCombo);
        if (existente == null) {
            grid.addRow(fila, new Label("Contrasena:"), passwordField);
        }

        dialog.getDialogPane().setContent(grid);

        dialog.showAndWait().filter(boton -> boton == ButtonType.OK).ifPresent(boton -> {
            try {
                if (existente == null) {
                    usuarioService.crear(usernameField.getText().trim(), passwordField.getText(),
                            nombresField.getText().trim(), rolCombo.getValue());
                } else {
                    usuarioService.editar(existente.getId(), nombresField.getText().trim(), rolCombo.getValue());
                }
                recargar();
            } catch (ValidacionException e) {
                mostrarAdvertencia(e.getMessage());
            }
        });
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }

    private void mostrarInfo(String mensaje) {
        new Alert(Alert.AlertType.INFORMATION, mensaje, ButtonType.OK).showAndWait();
    }
}
