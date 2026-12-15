package pe.edu.sigfa.backup.ui;

import java.io.File;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.stage.FileChooser;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.backup.service.BackupService;
import pe.edu.sigfa.backup.service.InfoBackup;
import pe.edu.sigfa.common.exception.SigfaException;

/**
 * Pantalla de respaldo/restauracion (Fase 14). Una restauracion exitosa
 * deja el DataSource de Spring cerrado (ver BackupService), asi que esta
 * pantalla cierra la aplicacion inmediatamente despues -- el usuario debe
 * volver a abrir SIGFA para seguir trabajando con la base restaurada.
 */
@Component
public class BackupController {

    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final BackupService backupService;

    @FXML
    private TableView<InfoBackup> tabla;
    @FXML
    private TableColumn<InfoBackup, String> colArchivo;
    @FXML
    private TableColumn<InfoBackup, String> colFecha;
    @FXML
    private TableColumn<InfoBackup, String> colTamano;

    public BackupController(BackupService backupService) {
        this.backupService = backupService;
    }

    @FXML
    public void initialize() {
        colArchivo.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().nombreArchivo()));
        colFecha.setCellValueFactory(d -> new SimpleStringProperty(FORMATO_FECHA.format(d.getValue().fecha())));
        colTamano.setCellValueFactory(d -> new SimpleStringProperty(formatearTamano(d.getValue().tamanoBytes())));
        recargar();
    }

    private void recargar() {
        tabla.getItems().setAll(backupService.listar());
    }

    @FXML
    public void onRespaldar() {
        try {
            var archivo = backupService.respaldar();
            recargar();
            mostrarInfo("Respaldo creado:\n" + archivo);
        } catch (SigfaException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    @FXML
    public void onRestaurarSeleccionado() {
        InfoBackup seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un respaldo de la lista.");
            return;
        }
        confirmarYRestaurar(seleccionado.archivo());
    }

    @FXML
    public void onRestaurarDesdeArchivo() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar archivo de respaldo");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Base de datos SIGFA", "*.db"));
        File archivo = chooser.showOpenDialog(tabla.getScene().getWindow());
        if (archivo != null) {
            confirmarYRestaurar(archivo.toPath());
        }
    }

    private void confirmarYRestaurar(java.nio.file.Path archivo) {
        Alert confirmacion = new Alert(Alert.AlertType.CONFIRMATION,
                "Esto reemplazara TODOS los datos actuales por el contenido de:\n" + archivo
                        + "\n\nSe creara un respaldo de seguridad del estado actual antes de continuar, "
                        + "pero la aplicacion se cerrara al terminar y debera volver a abrirla.\n\n"
                        + "¿Desea continuar?",
                ButtonType.YES, ButtonType.NO);
        confirmacion.setHeaderText("Restaurar respaldo");
        Optional<ButtonType> respuesta = confirmacion.showAndWait();
        if (respuesta.isEmpty() || respuesta.get() != ButtonType.YES) {
            return;
        }

        try {
            backupService.restaurar(archivo);
        } catch (SigfaException e) {
            mostrarAdvertencia(e.getMessage());
            return;
        }

        Alert listo = new Alert(Alert.AlertType.INFORMATION,
                "Restauracion completada. SIGFA se cerrara ahora; vuelva a abrirlo para continuar.",
                ButtonType.OK);
        listo.setHeaderText(null);
        listo.showAndWait();
        Platform.exit();
    }

    @FXML
    public void onCerrar() {
        tabla.fireEvent(new CerrarVistaEvent());
    }

    private String formatearTamano(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.ROOT, "%.1f KB", kb);
        }
        return String.format(Locale.ROOT, "%.1f MB", kb / 1024.0);
    }

    private void mostrarInfo(String mensaje) {
        Alert alerta = new Alert(Alert.AlertType.INFORMATION, mensaje, ButtonType.OK);
        alerta.setHeaderText(null);
        alerta.showAndWait();
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
