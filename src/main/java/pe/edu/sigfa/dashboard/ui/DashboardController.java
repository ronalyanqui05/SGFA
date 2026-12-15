package pe.edu.sigfa.dashboard.ui;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;

import pe.edu.sigfa.dashboard.service.DashboardService;
import pe.edu.sigfa.dashboard.service.ResumenDashboard;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.shell.NavigationService;
import pe.edu.sigfa.shell.ThemeService;
import pe.edu.sigfa.shell.VistaHost;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.AuthService;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Pantalla mostrada justo despues del login (Fase 9): barra lateral de
 * navegacion, tarjetas KPI animadas y accesos rapidos, con los tonos
 * claro/oscuro de {@link ThemeService} (dashboard.css + sigfa.css). Las
 * demas pantallas se muestran en el area de contenido de esta misma
 * ventana ({@link VistaHost}), con una pila para volver a la vista
 * anterior, en vez de abrir ventanas modales.
 */
@Component
public class DashboardController implements VistaHost {

    private final DashboardService dashboardService;
    private final InstitucionService institucionService;
    private final SesionActual sesionActual;
    private final AuthService authService;
    private final NavigationService navigationService;
    private final ThemeService themeService;

    @FXML
    private Label institucionLabel;
    @FXML
    private Label sesionLabel;
    @FXML
    private HBox tarjetasBox;
    @FXML
    private StackPane contenido;
    @FXML
    private VBox inicioBox;
    @FXML
    private Button volverButton;
    @FXML
    private Button estudiantesButton;
    @FXML
    private Button catalogosButton;
    @FXML
    private Button importarButton;
    @FXML
    private Label adminTitle;
    @FXML
    private Button usuariosButton;
    @FXML
    private Button claveEdicionButton;
    @FXML
    private Button institucionButton;
    @FXML
    private Button meritoButton;
    @FXML
    private Button reportesButton;
    @FXML
    private javafx.scene.layout.StackPane marcaLogo;
    @FXML
    private Label marcaLetra;
    @FXML
    private javafx.scene.image.ImageView marcaImagen;
    @FXML
    private Button backupButton;
    @FXML
    private Button auditoriaButton;
    @FXML
    private Button temaButton;

    private final Deque<Node> vistasAnteriores = new ArrayDeque<>();
    private final Deque<String> titulosAnteriores = new ArrayDeque<>();
    private String nombreInstitucion = "SIGFA";
    private String saludo = "";
    private String tituloActual;
    private Button seccionActiva;

    public DashboardController(DashboardService dashboardService, InstitucionService institucionService,
                                SesionActual sesionActual, AuthService authService, NavigationService navigationService,
                                ThemeService themeService, pe.edu.sigfa.shell.IdentidadVisual identidadVisual,
                                pe.edu.sigfa.usuario.service.UsuarioService usuarioService,
                                pe.edu.sigfa.nota.service.ClaveEdicionNotasService claveEdicionService) {
        this.claveEdicionService = claveEdicionService;
        this.usuarioService = usuarioService;
        this.identidadVisual = identidadVisual;
        this.dashboardService = dashboardService;
        this.institucionService = institucionService;
        this.sesionActual = sesionActual;
        this.authService = authService;
        this.navigationService = navigationService;
        this.themeService = themeService;
    }

    private final pe.edu.sigfa.shell.IdentidadVisual identidadVisual;
    private final pe.edu.sigfa.usuario.service.UsuarioService usuarioService;
    private final pe.edu.sigfa.nota.service.ClaveEdicionNotasService claveEdicionService;
    /** Referencia fuerte: la propiedad del logo (un singleton) solo guarda el listener de forma debil. */
    private javafx.beans.value.ChangeListener<javafx.scene.image.Image> alCambiarLogo;

    @FXML
    public void initialize() {
        mostrarLogoEnLaMarca(identidadVisual.logoProperty().get());
        alCambiarLogo = (obs, antes, ahora) -> mostrarLogoEnLaMarca(ahora);
        identidadVisual.logoProperty().addListener(new javafx.beans.value.WeakChangeListener<>(alCambiarLogo));
        actualizarNombreInstitucion();
        navigationService.registrarHost(this);
        contenido.addEventHandler(CerrarVistaEvent.CERRAR_VISTA, e -> {
            volver();
            e.consume();
        });
        mostrarCabeceraInicio();
        actualizarTextoTema();
        themeService.oscuroProperty().addListener((obs, antes, ahora) -> actualizarTextoTema());

        sesionActual.obtenerUsuarioActual().ifPresent(usuario -> {
            saludo = "Bienvenido, " + usuario.getNombres() + " (" + usuario.getRol() + ")";
            sesionLabel.setText(saludo);
            boolean esAdmin = usuario.getRol() == RolUsuario.ADMIN;
            adminTitle.setVisible(esAdmin);
            adminTitle.setManaged(esAdmin);
            usuariosButton.setVisible(esAdmin);
            usuariosButton.setManaged(esAdmin);
            institucionButton.setVisible(esAdmin);
            institucionButton.setManaged(esAdmin);
            backupButton.setVisible(esAdmin);
            backupButton.setManaged(esAdmin);
            claveEdicionButton.setVisible(esAdmin);
            claveEdicionButton.setManaged(esAdmin);
            auditoriaButton.setVisible(esAdmin);
            auditoriaButton.setManaged(esAdmin);
        });

        cargarResumen();
    }

    /** El cuadro "S" azul de la marca es el valor por defecto; con logo configurado se muestra el logo de la institucion. */
    private void mostrarLogoEnLaMarca(javafx.scene.image.Image logo) {
        boolean hayLogo = logo != null;
        marcaImagen.setImage(logo);
        marcaImagen.setVisible(hayLogo);
        marcaImagen.setManaged(hayLogo);
        marcaLetra.setVisible(!hayLogo);
        marcaLetra.setManaged(!hayLogo);
        marcaLogo.getStyleClass().remove("dash-marca-logo-imagen");
        if (hayLogo) {
            marcaLogo.getStyleClass().add("dash-marca-logo-imagen");
        }
    }

    private void cargarResumen() {
        ResumenDashboard resumen = dashboardService.obtenerResumen();
        tarjetasBox.getChildren().setAll(
                tarjeta("◈", "Estudiantes", String.valueOf(resumen.totalEstudiantes()), 0),
                tarjeta("✓", "Estudiantes activos", String.valueOf(resumen.estudiantesActivos()), 1),
                tarjeta("▤", "Programas", String.valueOf(resumen.totalProgramas()), 2),
                tarjeta("▥", "Planes de estudio", String.valueOf(resumen.totalPlanes()), 3),
                tarjeta("◴", "Periodo actual", resumen.periodoActualNombre() == null ? "-" : resumen.periodoActualNombre(), 4));
    }

    /** Tarjeta KPI: insignia de icono + entra con fade y desplazamiento escalonado; cuenta hasta el valor si es numerico. */
    private VBox tarjeta(String icono, String titulo, String valor, int indice) {
        Label iconoLabel = new Label(icono);
        iconoLabel.getStyleClass().add("dash-kpi-icon-glyph");
        StackPane iconoBox = new StackPane(iconoLabel);
        iconoBox.getStyleClass().add("dash-kpi-icon");

        Label valorLabel = new Label(valor);
        valorLabel.getStyleClass().add("dash-kpi-value");
        Label tituloLabel = new Label(titulo);
        tituloLabel.getStyleClass().add("dash-kpi-title");

        VBox caja = new VBox(10, iconoBox, valorLabel, tituloLabel);
        caja.getStyleClass().add("dash-card");
        HBox.setHgrow(caja, Priority.ALWAYS);
        caja.setMaxWidth(Double.MAX_VALUE);
        caja.setPrefWidth(160);
        caja.setOpacity(0);

        Duration retraso = Duration.millis(90L * indice);
        FadeTransition fade = new FadeTransition(Duration.millis(450), caja);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.setDelay(retraso);
        TranslateTransition subir = new TranslateTransition(Duration.millis(450), caja);
        subir.setFromY(18);
        subir.setToY(0);
        subir.setDelay(retraso);
        subir.setInterpolator(Interpolator.EASE_OUT);
        fade.play();
        subir.play();

        if (valor.matches("\\d{1,9}")) {
            int destino = Integer.parseInt(valor);
            SimpleIntegerProperty contador = new SimpleIntegerProperty(0);
            contador.addListener((obs, antes, ahora) -> valorLabel.setText(String.valueOf(ahora.intValue())));
            valorLabel.setText("0");
            Timeline conteo = new Timeline(new KeyFrame(Duration.millis(900),
                    new KeyValue(contador, destino, Interpolator.EASE_OUT)));
            conteo.setDelay(retraso);
            conteo.play();
        }
        return caja;
    }

    // ---------- Host de vistas ----------

    @Override
    public void mostrar(Parent vista, String titulo) {
        StackPane tarjeta = new StackPane(vista);
        tarjeta.getStyleClass().add("dash-view-card");
        vistasAnteriores.push(contenido.getChildren().get(0));
        titulosAnteriores.push(tituloActual == null ? "" : tituloActual);
        contenido.getChildren().setAll(tarjeta);
        // Fuerza el recalculo de estilos del Parent recien cargado: ver el
        // comentario de NavigationService.forzarRecalculoDeEstilos sobre
        // por que la primera pasada de CSS puede fallar en silencio.
        vista.applyCss();
        tituloActual = titulo;
        institucionLabel.setText(titulo);
        sesionLabel.setText(nombreInstitucion);
        volverButton.setVisible(true);
        volverButton.setManaged(true);
    }

    @Override
    public void volver() {
        if (vistasAnteriores.isEmpty()) {
            return;
        }
        contenido.getChildren().setAll(vistasAnteriores.pop());
        tituloActual = titulosAnteriores.pop();
        if (vistasAnteriores.isEmpty()) {
            irAInicio();
            actualizarNombreInstitucion();
            cargarResumen();
            mostrarCabeceraInicio();
        } else {
            institucionLabel.setText(tituloActual);
        }
    }

    @FXML
    public void onVolver() {
        volver();
    }

    /** Vuelve al inicio descartando la pila (navegacion desde la barra lateral). */
    private void irAInicio() {
        vistasAnteriores.clear();
        titulosAnteriores.clear();
        tituloActual = null;
        contenido.getChildren().setAll(inicioBox);
        marcarSeccion(null);
        volverButton.setVisible(false);
        volverButton.setManaged(false);
    }

    private void mostrarCabeceraInicio() {
        institucionLabel.setText(nombreInstitucion);
        sesionLabel.setText(saludo);
        volverButton.setVisible(false);
        volverButton.setManaged(false);
    }

    private void actualizarNombreInstitucion() {
        nombreInstitucion = institucionService.obtenerPrincipal().map(i -> i.getNombre()).orElse("SIGFA");
    }

    private void marcarSeccion(Button boton) {
        if (seccionActiva != null) {
            seccionActiva.getStyleClass().remove("dash-nav-button-active");
        }
        seccionActiva = boton;
        if (boton != null) {
            boton.getStyleClass().add("dash-nav-button-active");
        }
    }

    private void abrirSeccion(Button boton, String fxml, String titulo) {
        irAInicio();
        marcarSeccion(boton);
        navigationService.abrirVista(fxml, titulo);
    }

    // ---------- Acciones ----------

    @FXML
    public void onCambiarMiClave() {
        javafx.scene.control.Dialog<javafx.scene.control.ButtonType> dialogo = new javafx.scene.control.Dialog<>();
        dialogo.setTitle("Cambiar mi contrasena");
        dialogo.setHeaderText("Cuenta: " + sesionActual.obtenerUsuarioActual().map(u -> u.getUsername()).orElse(""));
        dialogo.getDialogPane().getButtonTypes().addAll(javafx.scene.control.ButtonType.OK, javafx.scene.control.ButtonType.CANCEL);
        javafx.scene.control.PasswordField actual = new javafx.scene.control.PasswordField();
        javafx.scene.control.PasswordField nueva = new javafx.scene.control.PasswordField();
        javafx.scene.control.PasswordField confirmacion = new javafx.scene.control.PasswordField();
        nueva.setPromptText("Minimo 8 caracteres");
        javafx.scene.layout.GridPane grid = new javafx.scene.layout.GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new javafx.geometry.Insets(16));
        grid.addRow(0, new javafx.scene.control.Label("Contrasena actual:"), actual);
        grid.addRow(1, new javafx.scene.control.Label("Contrasena nueva:"), nueva);
        grid.addRow(2, new javafx.scene.control.Label("Repetir la nueva:"), confirmacion);
        dialogo.getDialogPane().setContent(grid);
        javafx.application.Platform.runLater(actual::requestFocus);
        // el dialogo no se cierra si hay un error: se avisa y se puede corregir
        javafx.scene.Node ok = dialogo.getDialogPane().lookupButton(javafx.scene.control.ButtonType.OK);
        ok.addEventFilter(javafx.event.ActionEvent.ACTION, evento -> {
            try {
                usuarioService.cambiarMiPassword(actual.getText(), nueva.getText(), confirmacion.getText());
            } catch (pe.edu.sigfa.common.exception.ValidacionException e) {
                new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.WARNING, e.getMessage(),
                        javafx.scene.control.ButtonType.OK).showAndWait();
                evento.consume();
                return;
            }
            new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION,
                    "Contrasena actualizada. Use la nueva en su proximo inicio de sesion.",
                    javafx.scene.control.ButtonType.OK).showAndWait();
        });
        dialogo.showAndWait();
    }

    @FXML
    public void onClaveEdicionNotas() {
        javafx.scene.control.Dialog<javafx.scene.control.ButtonType> dialogo = new javafx.scene.control.Dialog<>();
        dialogo.setTitle("Clave de edicion de notas");
        dialogo.setHeaderText((claveEdicionService.estaDefinida() ? "Cambiar la clave" : "Definir la clave")
                + " que se pide para modificar notas ya registradas.\nEs distinta de su contrasena de acceso.");
        dialogo.getDialogPane().getButtonTypes().addAll(javafx.scene.control.ButtonType.OK, javafx.scene.control.ButtonType.CANCEL);
        javafx.scene.control.PasswordField acceso = new javafx.scene.control.PasswordField();
        javafx.scene.control.PasswordField nueva = new javafx.scene.control.PasswordField();
        javafx.scene.control.PasswordField confirmacion = new javafx.scene.control.PasswordField();
        nueva.setPromptText("Minimo 8 caracteres");
        javafx.scene.layout.GridPane grid = new javafx.scene.layout.GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new javafx.geometry.Insets(16));
        grid.addRow(0, new javafx.scene.control.Label("Su contrasena de acceso:"), acceso);
        grid.addRow(1, new javafx.scene.control.Label("Clave de edicion nueva:"), nueva);
        grid.addRow(2, new javafx.scene.control.Label("Repetir la clave nueva:"), confirmacion);
        dialogo.getDialogPane().setContent(grid);
        javafx.application.Platform.runLater(acceso::requestFocus);
        javafx.scene.Node ok = dialogo.getDialogPane().lookupButton(javafx.scene.control.ButtonType.OK);
        ok.addEventFilter(javafx.event.ActionEvent.ACTION, evento -> {
            try {
                claveEdicionService.definir(nueva.getText(), confirmacion.getText(), acceso.getText());
            } catch (pe.edu.sigfa.common.exception.ValidacionException e) {
                new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.WARNING, e.getMessage(),
                        javafx.scene.control.ButtonType.OK).showAndWait();
                evento.consume();
                return;
            }
            new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION,
                    "Clave de edicion de notas guardada.", javafx.scene.control.ButtonType.OK).showAndWait();
        });
        dialogo.showAndWait();
    }

    @FXML
    public void onLogout() {
        vistasAnteriores.clear();
        titulosAnteriores.clear();
        authService.cerrarSesion();
        navigationService.mostrarLogin();
    }

    @FXML
    public void onGestionarUsuarios() {
        abrirSeccion(usuariosButton, "/fxml/usuario/usuarios.fxml", "Gestion de usuarios");
    }

    @FXML
    public void onConfigurarInstitucion() {
        abrirSeccion(institucionButton, "/fxml/institucion/institucion.fxml", "Configuracion institucional");
    }

    @FXML
    public void onCatalogosAcademicos() {
        abrirSeccion(catalogosButton, "/fxml/programa/catalogos.fxml", "Catalogos academicos");
    }

    @FXML
    public void onEstudiantes() {
        abrirSeccion(estudiantesButton, "/fxml/estudiante/estudiantes.fxml", "Estudiantes");
    }

    @FXML
    public void onImportarExcel() {
        abrirSeccion(importarButton, "/fxml/importacion/importacion.fxml", "Importar desde Excel");
    }

    @FXML
    public void onOrdenMerito() {
        // Acceso directo: abre el Centro de reportes con el orden de merito ya elegido.
        irAInicio();
        marcarSeccion(meritoButton);
        navigationService.abrirVista("/fxml/reporte/reportes.fxml", "Orden de merito",
                controlador -> ((pe.edu.sigfa.reporte.ui.ReportesController) controlador).elegirOrdenMerito());
    }

    @FXML
    public void onReportes() {
        abrirSeccion(reportesButton, "/fxml/reporte/reportes.fxml", "Reportes");
    }

    @FXML
    public void onRespaldo() {
        abrirSeccion(backupButton, "/fxml/backup/backup.fxml", "Respaldo y restauracion");
    }

    @FXML
    public void onAuditoria() {
        abrirSeccion(auditoriaButton, "/fxml/auditoria/auditoria.fxml", "Auditoria");
    }

    @FXML
    public void onAlternarTema() {
        themeService.alternar();
    }

    private void actualizarTextoTema() {
        temaButton.setText(themeService.isOscuro() ? "☀   Modo claro" : "🌙   Modo oscuro");
    }
}
