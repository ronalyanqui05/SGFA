package pe.edu.sigfa;

import javafx.application.Application;
import pe.edu.sigfa.shell.SigfaJavaFxApp;

/**
 * Un lanzador separado de la subclase de {@link Application} evita el
 * chequeo de modulo JavaFX que falla cuando la clase con main() extiende
 * Application y se ejecuta desde un jar plano/shaded sin module-info.
 */
public class Launcher {

    public static void main(String[] args) {
        Application.launch(SigfaJavaFxApp.class, args);
    }
}
