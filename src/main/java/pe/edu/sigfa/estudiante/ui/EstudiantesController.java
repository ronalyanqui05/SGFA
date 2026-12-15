package pe.edu.sigfa.estudiante.ui;

import java.io.File;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import javafx.beans.property.SimpleStringProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.FileChooser;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.EstadoEstudiante;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.domain.Sexo;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import net.sf.jasperreports.engine.JasperPrint;

import pe.edu.sigfa.ficha.service.FichaService;
import pe.edu.sigfa.ficha.ui.HistorialFichasController;
import pe.edu.sigfa.ficha.ui.VistaPreviaFichaController;
import pe.edu.sigfa.nota.ui.RegistroNotasController;
import pe.edu.sigfa.ocr.service.ExtractorDatosEstudiante;
import pe.edu.sigfa.ocr.service.OcrService;
import pe.edu.sigfa.shell.NavigationService;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.trayectoria.ui.TrayectoriaController;

@Component
public class EstudiantesController {

    private final EstudianteService estudianteService;
    private final NavigationService navigationService;
    private final TrayectoriaService trayectoriaService;
    private final FichaService fichaService;
    private final OcrService ocrService;

    @FXML
    private TextField busquedaField;
    @FXML
    private CheckBox incluirInactivosCheck;
    @FXML
    private TableView<Estudiante> tabla;
    @FXML
    private TableColumn<Estudiante, String> colCodigo;
    @FXML
    private TableColumn<Estudiante, String> colDni;
    @FXML
    private TableColumn<Estudiante, String> colApellidosNombres;
    @FXML
    private TableColumn<Estudiante, String> colEstado;

    public EstudiantesController(EstudianteService estudianteService, NavigationService navigationService,
                                  TrayectoriaService trayectoriaService, FichaService fichaService,
                                  OcrService ocrService) {
        this.estudianteService = estudianteService;
        this.navigationService = navigationService;
        this.trayectoriaService = trayectoriaService;
        this.fichaService = fichaService;
        this.ocrService = ocrService;
    }

    @FXML
    public void initialize() {
        colCodigo.setCellValueFactory(d -> new SimpleStringProperty(vacioSiNulo(d.getValue().getCodigo())));
        colDni.setCellValueFactory(d -> new SimpleStringProperty(vacioSiNulo(d.getValue().getDni())));
        colApellidosNombres.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getApellidoPaterno()
                        + (d.getValue().getApellidoMaterno() == null ? "" : " " + d.getValue().getApellidoMaterno())
                        + ", " + d.getValue().getNombres()));
        colEstado.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getEstado().name()));

        // Busqueda en vivo: se filtra mientras se escribe (con una pausa corta para no consultar en cada tecla).
        javafx.animation.PauseTransition pausa = new javafx.animation.PauseTransition(javafx.util.Duration.millis(200));
        pausa.setOnFinished(e -> onBuscar());
        busquedaField.textProperty().addListener((obs, antes, ahora) -> pausa.playFromStart());
        incluirInactivosCheck.selectedProperty().addListener((obs, antes, ahora) -> onBuscar());

        onMostrarTodos();
    }

    @FXML
    public void onBuscar() {
        String texto = busquedaField.getText();
        Estudiante seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (texto == null || texto.isBlank()) {
            tabla.getItems().setAll(estudianteService.listar(incluirInactivosCheck.isSelected()));
        } else {
            tabla.getItems().setAll(estudianteService.buscar(texto));
        }
        if (seleccionado != null) {
            tabla.getItems().stream().filter(e -> e.getId().equals(seleccionado.getId())).findFirst()
                    .ifPresent(e -> tabla.getSelectionModel().select(e));
        }
    }

    @FXML
    public void onMostrarTodos() {
        busquedaField.clear();
        tabla.getItems().setAll(estudianteService.listar(incluirInactivosCheck.isSelected()));
    }

    @FXML
    public void onNuevo() {
        mostrarFormulario(null);
    }

    @FXML
    public void onEditar() {
        Estudiante seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un estudiante.");
            return;
        }
        mostrarFormulario(seleccionado);
    }

    @FXML
    public void onToggleEstado() {
        Estudiante seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un estudiante.");
            return;
        }
        EstadoEstudiante nuevoEstado = seleccionado.getEstado() == EstadoEstudiante.ACTIVO
                ? EstadoEstudiante.INACTIVO : EstadoEstudiante.ACTIVO;
        estudianteService.cambiarEstado(seleccionado.getId(), nuevoEstado);
        onMostrarTodos();
    }

    @FXML
    public void onTrayectoria() {
        Estudiante seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un estudiante.");
            return;
        }
        navigationService.abrirVista("/fxml/trayectoria/trayectoria.fxml",
                "Trayectoria academica",
                controlador -> ((TrayectoriaController) controlador).setEstudiante(seleccionado));
    }

    @FXML
    public void onRegistrarNotas() {
        Estudiante seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un estudiante.");
            return;
        }
        navigationService.abrirVista("/fxml/nota/registro-notas.fxml",
                "Registro de notas",
                controlador -> ((RegistroNotasController) controlador).setEstudiante(seleccionado));
    }

    @FXML
    public void onGenerarFicha() {
        Estudiante seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un estudiante.");
            return;
        }

        List<Trayectoria> trayectorias = trayectoriaService.listarPorEstudiante(seleccionado.getId());
        if (trayectorias.isEmpty()) {
            mostrarAdvertencia("El estudiante no tiene ninguna trayectoria registrada. Registre una antes de generar la ficha.");
            return;
        }

        if (trayectorias.size() == 1) {
            generarFichaPara(trayectorias.get(0));
            return;
        }

        elegirTrayectoria(trayectorias).ifPresent(this::generarFichaPara);
    }

    private Optional<Trayectoria> elegirTrayectoria(List<Trayectoria> trayectorias) {
        ChoiceDialog<Trayectoria> dialogo = new ChoiceDialog<>(trayectorias.get(0), trayectorias);
        dialogo.setTitle("Generar ficha");
        dialogo.setHeaderText("El estudiante tiene varias trayectorias.");
        dialogo.setContentText("Seleccione la trayectoria para la ficha:");
        dialogo.getItems().setAll(trayectorias);
        return dialogo.showAndWait();
    }

    private void generarFichaPara(Trayectoria trayectoria) {
        try {
            JasperPrint print = fichaService.previsualizar(trayectoria.getId());
            navigationService.abrirVista("/fxml/ficha/vista-previa-ficha.fxml",
                    "Vista previa - Ficha academica",
                    controlador -> ((VistaPreviaFichaController) controlador).setDatos(print, trayectoria.getId()));
        } catch (SigfaException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    @FXML
    public void onHistorialFichas() {
        Estudiante seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione un estudiante.");
            return;
        }

        List<Trayectoria> trayectorias = trayectoriaService.listarPorEstudiante(seleccionado.getId());
        if (trayectorias.isEmpty()) {
            mostrarAdvertencia("El estudiante no tiene ninguna trayectoria registrada.");
            return;
        }

        if (trayectorias.size() == 1) {
            abrirHistorial(trayectorias.get(0));
            return;
        }

        elegirTrayectoria(trayectorias).ifPresent(this::abrirHistorial);
    }

    private void abrirHistorial(Trayectoria trayectoria) {
        navigationService.abrirVista("/fxml/ficha/historial-fichas.fxml",
                "Historial de fichas",
                controlador -> ((HistorialFichasController) controlador).setTrayectoria(trayectoria));
    }

    private void mostrarFormulario(Estudiante existente) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(existente == null ? "Nuevo estudiante" : "Editar estudiante");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(16));

        TextField codigoField = new TextField();
        TextField dniField = new TextField();
        TextField nombresField = new TextField();
        TextField apellidoPaternoField = new TextField();
        TextField apellidoMaternoField = new TextField();
        DatePicker fechaNacimientoPicker = new DatePicker();
        ComboBox<Sexo> sexoCombo = new ComboBox<>();
        sexoCombo.getItems().add(null);
        sexoCombo.getItems().addAll(Sexo.values());
        TextField direccionField = new TextField();
        TextField telefonoField = new TextField();
        TextField correoField = new TextField();

        Button escanearButton = new Button("📷 Escanear documento (OCR)");
        Label estadoOcrLabel = new Label();
        estadoOcrLabel.getStyleClass().add("subtitle-label");
        escanearButton.setOnAction(e -> escanearDocumento(dialog, escanearButton, estadoOcrLabel, dniField,
                nombresField, apellidoPaternoField, apellidoMaternoField, fechaNacimientoPicker));

        if (existente != null) {
            codigoField.setText(existente.getCodigo());
            dniField.setText(existente.getDni());
            nombresField.setText(existente.getNombres());
            apellidoPaternoField.setText(existente.getApellidoPaterno());
            apellidoMaternoField.setText(existente.getApellidoMaterno());
            fechaNacimientoPicker.setValue(existente.getFechaNacimiento());
            sexoCombo.setValue(existente.getSexo());
            direccionField.setText(existente.getDireccion());
            telefonoField.setText(existente.getTelefono());
            correoField.setText(existente.getCorreo());
        }

        int fila = 0;
        if (existente == null) {
            grid.addRow(fila++, escanearButton, estadoOcrLabel);
        }
        grid.addRow(fila++, new Label("Codigo:"), codigoField);
        grid.addRow(fila++, new Label("DNI:"), dniField);
        grid.addRow(fila++, new Label("Nombres:"), nombresField);
        grid.addRow(fila++, new Label("Apellido paterno:"), apellidoPaternoField);
        grid.addRow(fila++, new Label("Apellido materno:"), apellidoMaternoField);
        grid.addRow(fila++, new Label("Fecha de nacimiento:"), fechaNacimientoPicker);
        grid.addRow(fila++, new Label("Sexo:"), sexoCombo);
        grid.addRow(fila++, new Label("Direccion:"), direccionField);
        grid.addRow(fila++, new Label("Telefono:"), telefonoField);
        grid.addRow(fila, new Label("Correo:"), correoField);

        dialog.getDialogPane().setContent(grid);

        dialog.showAndWait().filter(boton -> boton == ButtonType.OK).ifPresent(boton -> {
            try {
                LocalDate fechaNacimiento = fechaNacimientoPicker.getValue();
                Sexo sexo = sexoCombo.getValue();
                if (existente == null) {
                    estudianteService.crear(codigoField.getText(), dniField.getText(), nombresField.getText(),
                            apellidoPaternoField.getText(), apellidoMaternoField.getText(), fechaNacimiento, sexo,
                            direccionField.getText(), telefonoField.getText(), correoField.getText());
                } else {
                    estudianteService.editar(existente.getId(), codigoField.getText(), dniField.getText(),
                            nombresField.getText(), apellidoPaternoField.getText(), apellidoMaternoField.getText(),
                            fechaNacimiento, sexo, direccionField.getText(), telefonoField.getText(),
                            correoField.getText());
                }
                onMostrarTodos();
            } catch (ValidacionException e) {
                mostrarAdvertencia(e.getMessage());
            }
        });
    }

    /**
     * Corre OCR sobre una imagen/PDF elegida por el usuario en un hilo
     * aparte (puede tardar unos segundos) y, si reconoce DNI/nombres/
     * apellidos/fecha de nacimiento, precarga esos campos del formulario
     * -- nunca los guarda directamente, el usuario revisa y corrige antes
     * de confirmar con el boton de siempre (ver ExtractorDatosEstudiante).
     */
    private void escanearDocumento(Dialog<ButtonType> dialog, Button escanearButton, Label estadoLabel,
                                    TextField dniField, TextField nombresField, TextField apellidoPaternoField,
                                    TextField apellidoMaternoField, DatePicker fechaNacimientoPicker) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar documento escaneado");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Imagenes y PDF", "*.png", "*.jpg", "*.jpeg", "*.pdf"));
        File archivo = chooser.showOpenDialog(dialog.getDialogPane().getScene().getWindow());
        if (archivo == null) {
            return;
        }

        escanearButton.setDisable(true);
        estadoLabel.setText("Reconociendo texto, un momento...");

        Task<ExtractorDatosEstudiante.DatosDetectados> tarea = new Task<>() {
            @Override
            protected ExtractorDatosEstudiante.DatosDetectados call() {
                String texto = archivo.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")
                        ? ocrService.reconocerTextoPdf(archivo)
                        : ocrService.reconocerTexto(archivo);
                return ExtractorDatosEstudiante.extraer(texto);
            }
        };
        tarea.setOnSucceeded(e -> {
            ExtractorDatosEstudiante.DatosDetectados datos = tarea.getValue();
            if (datos.dni() != null) {
                dniField.setText(datos.dni());
            }
            if (datos.nombres() != null) {
                nombresField.setText(datos.nombres());
            }
            if (datos.apellidoPaterno() != null) {
                apellidoPaternoField.setText(datos.apellidoPaterno());
            }
            if (datos.apellidoMaterno() != null) {
                apellidoMaternoField.setText(datos.apellidoMaterno());
            }
            if (datos.fechaNacimiento() != null) {
                fechaNacimientoPicker.setValue(datos.fechaNacimiento());
            }
            escanearButton.setDisable(false);
            estadoLabel.setText(datos.dni() == null && datos.nombres() == null && datos.apellidoPaterno() == null
                    ? "No se reconocio ningun dato; revise manualmente."
                    : "Datos precargados -- revise y corrija antes de guardar.");
        });
        tarea.setOnFailed(e -> {
            escanearButton.setDisable(false);
            estadoLabel.setText("");
            String mensaje = tarea.getException() instanceof SigfaException se
                    ? se.getMessage() : "No se pudo procesar el documento.";
            mostrarAdvertencia(mensaje);
        });
        Thread hilo = new Thread(tarea, "sigfa-ocr-estudiante");
        hilo.setDaemon(true);
        hilo.start();
    }

    private String vacioSiNulo(String texto) {
        return texto == null ? "" : texto;
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
