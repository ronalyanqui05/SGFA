package pe.edu.sigfa.institucion.ui;

import java.io.File;

import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.stage.FileChooser;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.institucion.domain.Institucion;
import pe.edu.sigfa.institucion.service.InstitucionService;

@Component
public class InstitucionController {

    private final InstitucionService institucionService;

    @FXML
    private ImageView logoPreview;
    @FXML
    private ImageView fondoPreview;
    @FXML
    private TextField nombreField;
    @FXML
    private TextField siglasField;
    @FXML
    private TextField direccionField;
    @FXML
    private TextField telefonoField;
    @FXML
    private TextField correoField;

    private final pe.edu.sigfa.shell.IdentidadVisual identidadVisual;

    public InstitucionController(InstitucionService institucionService, pe.edu.sigfa.shell.IdentidadVisual identidadVisual) {
        this.institucionService = institucionService;
        this.identidadVisual = identidadVisual;
    }

    @FXML
    public void initialize() {
        institucionService.obtenerPrincipal().ifPresent(this::cargarEnFormulario);
    }

    private void cargarEnFormulario(Institucion institucion) {
        nombreField.setText(institucion.getNombre());
        siglasField.setText(institucion.getSiglas());
        direccionField.setText(institucion.getDireccion());
        telefonoField.setText(institucion.getTelefono());
        correoField.setText(institucion.getCorreo());
        mostrarLogo(institucion.getLogoPath());
        mostrarFondo(institucion.getFondoLoginPath());
    }

    private void mostrarLogo(String logoPath) {
        if (logoPath == null || logoPath.isBlank()) {
            logoPreview.setImage(null);
            return;
        }
        logoPreview.setImage(new Image(new File(logoPath).toURI().toString(), true));
    }

    @FXML
    public void onGuardar() {
        try {
            institucionService.guardar(
                    textoDe(nombreField), textoDe(siglasField), textoDe(direccionField),
                    textoDe(telefonoField), textoDe(correoField));
            mostrarInfo("Datos de la institucion guardados.");
        } catch (ValidacionException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    @FXML
    public void onCambiarLogo() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar logo");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Imagenes", "*.png", "*.jpg", "*.jpeg"));

        File archivo = chooser.showOpenDialog(logoPreview.getScene().getWindow());
        if (archivo == null) {
            return;
        }

        try {
            Institucion institucion = institucionService.actualizarLogo(archivo.toPath());
            mostrarLogo(institucion.getLogoPath());
            identidadVisual.recargar();   // menu lateral, login e icono de todas las ventanas
        } catch (ValidacionException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    @FXML
    public void onCambiarFondo() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar imagen de fondo");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Imagenes", "*.png", "*.jpg", "*.jpeg"));
        File archivo = chooser.showOpenDialog(fondoPreview.getScene().getWindow());
        if (archivo == null) {
            return;
        }
        try {
            Institucion institucion = institucionService.actualizarFondoLogin(archivo.toPath());
            mostrarFondo(institucion.getFondoLoginPath());
            identidadVisual.recargar();
        } catch (ValidacionException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    @FXML
    public void onQuitarFondo() {
        try {
            institucionService.quitarFondoLogin();
            mostrarFondo(null);
            identidadVisual.recargar();
        } catch (ValidacionException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    private void mostrarFondo(String ruta) {
        File f = ruta == null || ruta.isBlank() ? null : new File(ruta);
        fondoPreview.setImage(f != null && f.isFile() ? new Image(f.toURI().toString(), 192, 128, true, true) : null);
    }

    @FXML
    public void onCerrar() {
        nombreField.fireEvent(new CerrarVistaEvent());
    }

    private String textoDe(TextField field) {
        String texto = field.getText();
        return texto == null || texto.isBlank() ? null : texto.trim();
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }

    private void mostrarInfo(String mensaje) {
        new Alert(Alert.AlertType.INFORMATION, mensaje, ButtonType.OK).showAndWait();
    }
}
