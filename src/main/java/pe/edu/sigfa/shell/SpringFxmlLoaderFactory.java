package pe.edu.sigfa.shell;

import javafx.fxml.FXMLLoader;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

/**
 * Crea FXMLLoader con un controllerFactory respaldado por Spring, de modo
 * que los controllers FXML sean beans @Component con inyeccion normal.
 */
@Component
public class SpringFxmlLoaderFactory {

    private final ApplicationContext context;

    public SpringFxmlLoaderFactory(ApplicationContext context) {
        this.context = context;
    }

    public FXMLLoader create(String fxmlClasspathPath) {
        FXMLLoader loader = new FXMLLoader(getClass().getResource(fxmlClasspathPath));
        loader.setControllerFactory(context::getBean);
        return loader;
    }
}
