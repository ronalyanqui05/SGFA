package pe.edu.sigfa.reporte.ui;

import java.io.File;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.GridPane;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.reporte.domain.DocumentoEmitido;
import pe.edu.sigfa.reporte.domain.EstadoDocumento;
import pe.edu.sigfa.reporte.service.DocumentoOficialService;
import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.shell.NavigationService;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Historial de los documentos oficiales emitidos desde el Centro de reportes: cada uno se puede volver a abrir
 * exactamente como se emitio (el PDF guardado), el administrador puede anularlo, y cualquiera puede comprobar si un
 * papel con cierto numero y codigo de verificacion corresponde a un documento emitido.
 */
@Component
@Scope("prototype")
public class DocumentosEmitidosController {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final DocumentoOficialService servicio;
    private final SesionActual sesionActual;
    private final NavigationService navigationService;

    @FXML
    private TableView<DocumentoEmitido> tabla;
    @FXML
    private Button anularButton;
    @FXML
    private Label estadoLabel;

    public DocumentosEmitidosController(DocumentoOficialService servicio, SesionActual sesionActual,
                                         NavigationService navigationService) {
        this.servicio = servicio;
        this.sesionActual = sesionActual;
        this.navigationService = navigationService;
    }

    @FXML
    public void initialize() {
        tabla.getColumns().add(texto("Numero", 150, d -> d.getCorrelativo()));
        tabla.getColumns().add(texto("Documento", 170, DocumentoEmitido::getTitulo));
        tabla.getColumns().add(texto("Detalle", 430, d -> d.getDescripcion() == null ? "" : d.getDescripcion()));
        tabla.getColumns().add(texto("Fecha", 90, d -> d.getFechaEmision().format(FECHA)));
        tabla.getColumns().add(texto("Emitido por", 160, d -> d.getUsuario() == null ? "" : d.getUsuario().getNombres()));

        TableColumn<DocumentoEmitido, String> estado = texto("Estado", 90, d -> d.getEstado().name());
        estado.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(String valor, boolean vacio) {
                super.updateItem(valor, vacio);
                setText(vacio ? null : valor);
                setStyle(vacio ? "" : "-fx-font-weight: bold; -fx-text-fill: "
                        + (EstadoDocumento.ANULADO.name().equals(valor) ? "#c62828" : "#1e8e3e") + ";");
            }
        });
        tabla.getColumns().add(estado);
        tabla.getColumns().add(texto("Motivo de anulacion", 200, d -> d.getObservacion() == null ? "" : d.getObservacion()));

        boolean admin = sesionActual.obtenerUsuarioActual().map(u -> u.getRol() == RolUsuario.ADMIN).orElse(false);
        anularButton.setVisible(admin);
        anularButton.setManaged(admin);
        tabla.setPlaceholder(new Label("Aun no se emitio ningun documento oficial."));
        recargar();
    }

    private TableColumn<DocumentoEmitido, String> texto(String titulo, double ancho,
                                                         java.util.function.Function<DocumentoEmitido, String> valor) {
        TableColumn<DocumentoEmitido, String> col = new TableColumn<>(titulo);
        col.setCellValueFactory(d -> new ReadOnlyStringWrapper(valor.apply(d.getValue())));
        col.setPrefWidth(ancho);
        return col;
    }

    private void recargar() {
        tabla.getItems().setAll(servicio.listar());
        estadoLabel.setText(tabla.getItems().size() + " documento(s) emitido(s).");
    }

    @FXML
    public void onActualizar() {
        recargar();
    }

    @FXML
    public void onAbrir() {
        DocumentoEmitido d = tabla.getSelectionModel().getSelectedItem();
        if (d == null) {
            aviso("Seleccione un documento de la lista.");
            return;
        }
        File archivo = servicio.archivo(d).toFile();
        if (!archivo.isFile()) {
            aviso("No se encontro el archivo del documento (" + archivo + "). Puede haberse movido o borrado.");
            return;
        }
        try {
            byte[] pdf = java.nio.file.Files.readAllBytes(archivo.toPath());
            navigationService.abrirVista("/fxml/reporte/vista-previa-pdf.fxml", d.getTitulo() + " " + d.getCorrelativo(),
                    controlador -> ((VistaPreviaPdfController) controlador).setDatos(pdf, archivo.getName()));
        } catch (java.io.IOException e) {
            aviso("No se pudo abrir el PDF. Esta en:\n" + archivo);
        }
    }

    @FXML
    public void onAnular() {
        DocumentoEmitido d = tabla.getSelectionModel().getSelectedItem();
        if (d == null) {
            aviso("Seleccione un documento de la lista.");
            return;
        }
        if (d.getEstado() == EstadoDocumento.ANULADO) {
            aviso("Ese documento ya esta anulado.");
            return;
        }
        TextInputDialog dialogo = new TextInputDialog();
        dialogo.setTitle("Anular documento");
        dialogo.setHeaderText("Anular " + d.getCorrelativo());
        dialogo.setContentText("Motivo de la anulacion:");
        Optional<String> motivo = dialogo.showAndWait();
        if (motivo.isEmpty()) {
            return;
        }
        try {
            servicio.anular(d.getId(), motivo.get());
            recargar();
        } catch (SigfaException e) {
            aviso(e.getMessage());
        }
    }

    /** Comprueba un papel: si ese numero y codigo corresponden a un documento emitido (y si sigue vigente). */
    @FXML
    public void onVerificar() {
        Dialog<ButtonType> dialogo = new Dialog<>();
        dialogo.setTitle("Verificar documento");
        dialogo.setHeaderText("Escriba el numero y el codigo de verificacion impresos en el documento.");
        TextField numero = new TextField();
        numero.setPromptText("Ej. OM-000001-2026");
        TextField codigo = new TextField();
        codigo.setPromptText("Ej. A1B2-C3D4-E5F6");
        GridPane panel = new GridPane();
        panel.setHgap(8);
        panel.setVgap(8);
        panel.addRow(0, new Label("Numero"), numero);
        panel.addRow(1, new Label("Codigo"), codigo);
        dialogo.getDialogPane().setContent(panel);
        dialogo.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        if (dialogo.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        Optional<DocumentoEmitido> encontrado = servicio.verificar(numero.getText(), codigo.getText());
        if (encontrado.isEmpty()) {
            Alert a = new Alert(Alert.AlertType.ERROR, "Ese numero y codigo NO corresponden a ningun documento emitido por "
                    + "este sistema. El documento puede estar alterado o no ser oficial.", ButtonType.OK);
            a.setHeaderText("No verificado");
            a.showAndWait();
            return;
        }
        DocumentoEmitido d = encontrado.get();
        boolean vigente = d.getEstado() == EstadoDocumento.EMITIDO;
        Alert a = new Alert(vigente ? Alert.AlertType.INFORMATION : Alert.AlertType.WARNING,
                d.getTitulo() + " " + d.getCorrelativo() + "\nEmitido el " + d.getFechaEmision().format(FECHA)
                        + (d.getUsuario() == null ? "" : " por " + d.getUsuario().getNombres())
                        + (d.getDescripcion() == null ? "" : "\n" + d.getDescripcion())
                        + (vigente ? "" : "\n\nESTE DOCUMENTO FUE ANULADO: " + d.getObservacion()), ButtonType.OK);
        a.setHeaderText(vigente ? "Documento verificado" : "Documento verificado pero ANULADO");
        a.showAndWait();
    }

    @FXML
    public void onCerrar() {
        tabla.fireEvent(new CerrarVistaEvent());
    }

    private void aviso(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
