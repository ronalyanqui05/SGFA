package pe.edu.sigfa.shell;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Stage;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import pe.edu.sigfa.SigfaApplication;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.ConfiguracionInicialService;

public class SigfaJavaFxApp extends Application {

    private ConfigurableApplicationContext context;

    @Override
    public void init() {
        context = new SpringApplicationBuilder(SigfaApplication.class)
                .headless(false)
                .run();
    }

    @Override
    public void start(Stage stage) {
        NavigationService navigationService = context.getBean(NavigationService.class);
        navigationService.inicializar(stage);

        mostrarCredencialesInicialesSiCorresponde();
        if (!registrarUsuarioInicialSiCorresponde()) {
            Platform.exit();   // cerro el registro sin crear el usuario: no hay con que entrar
            return;
        }

        stage.setTitle("SIGFA - Sistema de Gestion de Fichas Academicas");
        navigationService.mostrarLogin();
        stage.show();
    }

    @Override
    public void stop() {
        context.close();
        Platform.exit();
    }

    /**
     * PC nueva con los datos que trajo el instalador: pide, una sola vez, el usuario y la contrasena del administrador.
     *
     * @return false si se cerro el registro sin crear el usuario.
     */
    private boolean registrarUsuarioInicialSiCorresponde() {
        ConfiguracionInicialService servicio = context.getBean(ConfiguracionInicialService.class);
        if (!servicio.estaPendiente()) {
            return true;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("SIGFA - Registro inicial");
        dialog.setHeaderText("Bienvenido. Cree su usuario para entrar al sistema.\nEsto se pide solo la primera vez en esta PC.");
        ButtonType crear = new ButtonType("Crear usuario", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(crear, ButtonType.CANCEL);

        TextField usuario = new TextField();
        TextField nombres = new TextField();
        PasswordField clave = new PasswordField();
        PasswordField repetir = new PasswordField();
        Label error = new Label();
        error.setStyle("-fx-text-fill: #c0392b;");
        error.setWrapText(true);
        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(16));
        grid.addRow(0, new Label("Usuario:"), usuario);
        grid.addRow(1, new Label("Nombres y apellidos:"), nombres);
        grid.addRow(2, new Label("Contrasena (min. 8):"), clave);
        grid.addRow(3, new Label("Repetir contrasena:"), repetir);
        grid.add(error, 0, 4, 2, 1);
        dialog.getDialogPane().setContent(grid);

        // el registro no se cierra mientras algo no valide: se avisa y se queda abierto
        ((Button) dialog.getDialogPane().lookupButton(crear)).addEventFilter(javafx.event.ActionEvent.ACTION, evento -> {
            try {
                servicio.completar(usuario.getText(), nombres.getText(), clave.getText(), repetir.getText());
            } catch (ValidacionException e) {
                error.setText(e.getMessage());
                evento.consume();
            }
        });
        boolean creado = dialog.showAndWait().filter(b -> b == crear).isPresent();
        if (creado) {
            new Alert(Alert.AlertType.INFORMATION, "Usuario creado. Ahora ingrese con su usuario y contrasena.", ButtonType.OK)
                    .showAndWait();
        }
        return creado;
    }

    private void mostrarCredencialesInicialesSiCorresponde() {
        context.getBean(AdminBootstrapResult.class).consumir().ifPresent(credenciales -> {
            TextArea area = new TextArea(
                    "Usuario: " + credenciales.username() + "\n"
                            + "Contrasena: " + credenciales.password() + "\n\n"
                            + "Anote esta contrasena ahora. No volvera a mostrarse.");
            area.setEditable(false);
            area.setWrapText(true);
            area.setPrefRowCount(4);

            Alert alert = new Alert(Alert.AlertType.INFORMATION, "", ButtonType.OK);
            alert.setTitle("Usuario administrador creado");
            alert.setHeaderText("Se genero un usuario administrador inicial");
            alert.getDialogPane().setContent(area);
            alert.showAndWait();
        });
    }
}
