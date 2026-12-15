package pe.edu.sigfa.programa.ui;

import javafx.fxml.FXML;
import javafx.scene.control.TabPane;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.periodo.ui.PeriodosTabController;
import pe.edu.sigfa.shell.Refrescable;

/**
 * Controller del contenedor de pestanas de Catalogos academicos
 * (catalogos.fxml). Las 6 pestanas se cargan todas de una vez via
 * {@code fx:include} y quedan vivas mientras la pantalla esta abierta, asi
 * que crear un dato en una pestana (p.ej. un Plan nuevo) no actualiza por
 * si solo los combos de las demas que dependen de ese catalogo (p.ej. el
 * combo de planes en "Ciclos"). En vez de que el usuario tenga que cerrar
 * y reabrir la pantalla para verlo, cada pestana se refresca sola
 * ({@link Refrescable#refrescarAlMostrar()}) justo al volverse visible.
 */
@Component
public class CatalogosController {

    @FXML
    private TabPane tabPane;

    // JavaFX inyecta estos campos automaticamente por convencion de
    // nombre: fx:include fx:id="programasTab" -> campo "programasTabController".
    @FXML
    private ProgramasTabController programasTabController;
    @FXML
    private PlanesTabController planesTabController;
    @FXML
    private CiclosTabController ciclosTabController;
    @FXML
    private CursosTabController cursosTabController;
    @FXML
    private PlanCursosTabController planCursosTabController;
    @FXML
    private PeriodosTabController periodosTabController;

    @FXML
    public void initialize() {
        Refrescable[] porPestana = {
                programasTabController, planesTabController, ciclosTabController,
                cursosTabController, planCursosTabController, periodosTabController
        };
        tabPane.getSelectionModel().selectedIndexProperty().addListener((obs, antes, indice) -> {
            int i = indice.intValue();
            if (i >= 0 && i < porPestana.length) {
                porPestana[i].refrescarAlMostrar();
            }
        });
    }
}
