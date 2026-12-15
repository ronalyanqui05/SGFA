package pe.edu.sigfa.ficha.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperPrint;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.ficha.service.FichaConfirmada;
import pe.edu.sigfa.ficha.service.FichaService;
import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.shell.VisorPdf;

/**
 * Vista previa interactiva de la ficha (Fase 11). Antes mostraba el visor Swing de JasperReports incrustado con
 * {@code SwingNode}, cuya barra de herramientas se recortaba con el escalado de pantalla de Windows; ahora la ficha se
 * convierte a PDF y se muestra en {@link VisorPdf}, un visor nativo de JavaFX (paginar, zoom, imprimir, guardar).
 *
 * <p>Fase 12: lo que llega primero es siempre un borrador (sin correlativo, sin persistir). El boton "Confirmar y
 * guardar" es la unica via para convertirlo en un documento oficial -- consume el siguiente numero correlativo, muestra
 * el PDF oficial guardado y se deshabilita para que no se puedan generar dos fichas oficiales desde la misma vista
 * previa.</p>
 */
@Component
public class VistaPreviaFichaController {

    private final FichaService fichaService;

    @FXML
    private VisorPdf visor;
    @FXML
    private Button botonConfirmar;

    private Long trayectoriaId;

    public VistaPreviaFichaController(FichaService fichaService) {
        this.fichaService = fichaService;
    }

    public void setDatos(JasperPrint print, Long trayectoriaId) {
        this.trayectoriaId = trayectoriaId;
        visor.mostrar(aPdf(print), "ficha_academica_borrador.pdf");
    }

    private static byte[] aPdf(JasperPrint print) {
        try {
            return JasperExportManager.exportReportToPdf(print);
        } catch (JRException e) {
            throw new SigfaException("No se pudo preparar la vista previa de la ficha.", e);
        }
    }

    @FXML
    public void onConfirmar() {
        try {
            FichaConfirmada confirmada = fichaService.confirmarYGuardar(trayectoriaId);
            // Se muestra el PDF oficial tal como quedo guardado (el snapshot), no una regeneracion.
            Path archivo = Path.of(confirmada.registro().getArchivoPath());
            byte[] pdf = Files.isRegularFile(archivo) ? Files.readAllBytes(archivo) : aPdf(confirmada.print());
            visor.mostrar(pdf, archivo.getFileName().toString());
            botonConfirmar.setDisable(true);

            Alert alerta = new Alert(Alert.AlertType.INFORMATION,
                    "Ficha oficial generada: N° " + confirmada.registro().getCorrelativo()
                            + "\nArchivo: " + confirmada.registro().getArchivoPath());
            alerta.setHeaderText(null);
            alerta.showAndWait();
        } catch (SigfaException e) {
            Alert alerta = new Alert(Alert.AlertType.WARNING, e.getMessage());
            alerta.setHeaderText(null);
            alerta.showAndWait();
        } catch (IOException e) {
            Alert alerta = new Alert(Alert.AlertType.WARNING, "La ficha se genero pero no se pudo mostrar: " + e.getMessage());
            alerta.setHeaderText(null);
            alerta.showAndWait();
        }
    }

    @FXML
    public void onCerrar() {
        visor.liberar();
        visor.fireEvent(new CerrarVistaEvent());
    }
}
