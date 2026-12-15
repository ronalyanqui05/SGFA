package pe.edu.sigfa.reporte.ui;

import javafx.fxml.FXML;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.shell.VisorPdf;

/** Vista previa de cualquier PDF (un reporte, un documento oficial emitido) en el visor integrado de la aplicacion. */
@Component
@Scope("prototype")
public class VistaPreviaPdfController {

    @FXML
    private VisorPdf visor;

    /** Se llama justo despues de cargar la pantalla. */
    public void setDatos(byte[] pdf, String nombreArchivo) {
        visor.mostrar(pdf, nombreArchivo);
    }

    @FXML
    public void onCerrar() {
        visor.liberar();
        visor.fireEvent(new CerrarVistaEvent());
    }
}
