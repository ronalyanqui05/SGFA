package pe.edu.sigfa.ficha.ui;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.util.Optional;

import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextInputDialog;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.ficha.domain.EstadoFicha;
import pe.edu.sigfa.ficha.domain.FichaGenerada;
import pe.edu.sigfa.ficha.service.FichaService;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Historial de fichas oficiales ya emitidas para una trayectoria (Fase 12).
 * Cada fila apunta al PDF exacto que se guardo al confirmarse -- "ver" abre
 * ese archivo con el visor de PDF del sistema en vez de re-renderizar,
 * precisamente para no poder mostrar nunca un documento distinto al que se
 * emitio originalmente.
 */
@Component
public class HistorialFichasController {

    private final FichaService fichaService;
    private final SesionActual sesionActual;

    private Trayectoria trayectoria;

    @FXML
    private Label tituloLabel;
    @FXML
    private TableView<FichaGenerada> tabla;
    @FXML
    private TableColumn<FichaGenerada, String> colCorrelativo;
    @FXML
    private TableColumn<FichaGenerada, String> colFecha;
    @FXML
    private TableColumn<FichaGenerada, String> colUsuario;
    @FXML
    private TableColumn<FichaGenerada, String> colEstado;
    @FXML
    private TableColumn<FichaGenerada, String> colObservacion;
    @FXML
    private Button botonAnular;

    public HistorialFichasController(FichaService fichaService, SesionActual sesionActual) {
        this.fichaService = fichaService;
        this.sesionActual = sesionActual;
    }

    @FXML
    public void initialize() {
        colCorrelativo.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getCorrelativo()));
        colFecha.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getFechaGeneracion().toString()));
        colUsuario.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getUsuario() == null ? "-" : d.getValue().getUsuario().getUsername()));
        colEstado.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getEstado().name()));
        colObservacion.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getObservacion() == null ? "" : d.getValue().getObservacion()));

        boolean esAdmin = sesionActual.obtenerUsuarioActual()
                .map(u -> u.getRol() == RolUsuario.ADMIN)
                .orElse(false);
        botonAnular.setVisible(esAdmin);
        botonAnular.setManaged(esAdmin);
    }

    /** Llamado por NavigationService justo despues de cargar el FXML (ver EstudiantesController.abrirHistorial). */
    public void setTrayectoria(Trayectoria trayectoria) {
        this.trayectoria = trayectoria;
        Trayectoria t = trayectoria;
        tituloLabel.setText("Historial de fichas - " + t.getEstudiante().getApellidoPaterno()
                + (t.getEstudiante().getApellidoMaterno() == null ? "" : " " + t.getEstudiante().getApellidoMaterno())
                + ", " + t.getEstudiante().getNombres());
        recargar();
    }

    private void recargar() {
        tabla.getItems().setAll(fichaService.listarPorTrayectoria(trayectoria.getId()));
    }

    @FXML
    public void onVer() {
        FichaGenerada seleccionada = tabla.getSelectionModel().getSelectedItem();
        if (seleccionada == null) {
            mostrarAdvertencia("Seleccione una ficha.");
            return;
        }
        try {
            Desktop.getDesktop().open(new File(seleccionada.getArchivoPath()));
        } catch (IOException | UnsupportedOperationException e) {
            mostrarAdvertencia("No se pudo abrir el archivo: " + e.getMessage());
        }
    }

    @FXML
    public void onAnular() {
        FichaGenerada seleccionada = tabla.getSelectionModel().getSelectedItem();
        if (seleccionada == null) {
            mostrarAdvertencia("Seleccione una ficha.");
            return;
        }
        if (seleccionada.getEstado() == EstadoFicha.ANULADA) {
            mostrarAdvertencia("Esa ficha ya esta anulada.");
            return;
        }

        TextInputDialog dialogo = new TextInputDialog();
        dialogo.setTitle("Anular ficha");
        dialogo.setHeaderText("Anular la ficha " + seleccionada.getCorrelativo());
        dialogo.setContentText("Motivo:");
        Optional<String> motivo = dialogo.showAndWait();
        if (motivo.isEmpty()) {
            return;
        }

        try {
            fichaService.anular(seleccionada.getId(), motivo.get());
            recargar();
        } catch (SigfaException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    @FXML
    public void onCerrar() {
        tabla.fireEvent(new CerrarVistaEvent());
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
