package pe.edu.sigfa.ocr.ui;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.stage.FileChooser;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.ocr.service.LectorReportesPdf;
import pe.edu.sigfa.ocr.service.LectorReportesPdf.HojaLeida;
import pe.edu.sigfa.ocr.service.ResolutorReporte;
import pe.edu.sigfa.ocr.service.ResolutorReporte.Estado;
import pe.edu.sigfa.ocr.service.ResolutorReporte.Propuesta;
import pe.edu.sigfa.ocr.service.ResolutorReporte.ResultadoGuardado;
import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.shell.NavigationService;

/**
 * Importa un PDF escaneado con muchos reportes de calificaciones (una hoja = un estudiante). Lee todas las hojas con
 * OCR y muestra una lista con el estado de cada una; las que quedan <b>LISTO</b> (estudiante, plan, ciclo, periodo y
 * cursos identificados y promedio que cuadra) vienen marcadas, las dudosas se abren en la pantalla de un estudiante
 * para corregirlas, y nada se guarda hasta pulsar "Guardar marcadas" y confirmar (el OCR es un asistente de llenado,
 * no un importador automatico, ver ADR 0001).
 */
@Component
@Scope("prototype")
public class OcrReporteLoteController {

    private static final String LISTO = "LISTO";
    private static final String REVISAR = "REVISAR";
    private static final String GUARDADO = "GUARDADO";
    private static final String ERROR = "ERROR";

    private final LectorReportesPdf lector;
    private final ResolutorReporte resolutor;
    private final NavigationService navigationService;

    @FXML
    private Label archivoLabel;
    @FXML
    private Button leerButton;
    @FXML
    private Button cancelarButton;
    @FXML
    private ProgressBar progreso;
    @FXML
    private Label progresoLabel;
    @FXML
    private TableView<FilaLote> tabla;
    @FXML
    private Label resumenLabel;
    @FXML
    private Button guardarButton;
    @FXML
    private TextArea resultadoArea;

    private File pdf;
    private final AtomicBoolean cancelar = new AtomicBoolean();

    public OcrReporteLoteController(LectorReportesPdf lector, ResolutorReporte resolutor,
                                     NavigationService navigationService) {
        this.lector = lector;
        this.resolutor = resolutor;
        this.navigationService = navigationService;
    }

    @FXML
    public void initialize() {
        tabla.setEditable(true);

        TableColumn<FilaLote, Boolean> colMarca = new TableColumn<>("Guardar");
        colMarca.setCellValueFactory(d -> d.getValue().marcada);
        colMarca.setCellFactory(CheckBoxTableCell.forTableColumn(colMarca));
        colMarca.setEditable(true);
        colMarca.setPrefWidth(62);

        TableColumn<FilaLote, String> colHoja = texto("Hoja", f -> String.valueOf(f.hoja.numero()), 48);
        TableColumn<FilaLote, String> colMatricula = texto("Matricula", f -> f.propuesta.matricula() == null
                ? "(no se leyo)" : f.propuesta.matricula(), 90);
        TableColumn<FilaLote, String> colEstudiante = texto("Estudiante", FilaLote::estudiante, 220);
        TableColumn<FilaLote, String> colDestino = texto("Plan / Ciclo / Periodo", FilaLote::destino, 230);
        TableColumn<FilaLote, String> colCursos = texto("Cursos", f -> f.propuesta.cursosEmparejados() + "/"
                + f.propuesta.cursos().size(), 60);
        TableColumn<FilaLote, String> colPromedio = texto("Promedio (calc. / impreso)", FilaLote::promedios, 150);

        TableColumn<FilaLote, String> colEstado = new TableColumn<>("Estado");
        colEstado.setCellValueFactory(d -> d.getValue().estado);
        colEstado.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(String estado, boolean vacio) {
                super.updateItem(estado, vacio);
                setText(vacio ? null : estado);
                setStyle(vacio ? "" : "-fx-font-weight: bold; -fx-text-fill: " + switch (estado) {
                    case LISTO -> "#1e8e3e";
                    case REVISAR -> "#c77700";
                    case ERROR -> "#c62828";
                    default -> "#6b7280";   // GUARDADO
                } + ";");
            }
        });
        colEstado.setPrefWidth(90);

        TableColumn<FilaLote, String> colAvisos = new TableColumn<>("Avisos");
        colAvisos.setCellValueFactory(d -> d.getValue().mensaje);
        colAvisos.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(String mensaje, boolean vacio) {
                super.updateItem(mensaje, vacio);
                setText(vacio || mensaje == null ? null : mensaje.lines().findFirst().orElse(""));
                setTooltip(vacio || mensaje == null || mensaje.isBlank() ? null : new Tooltip(mensaje));
            }
        });
        colAvisos.setPrefWidth(420);

        tabla.getColumns().addAll(colMarca, colHoja, colMatricula, colEstudiante, colDestino, colCursos, colPromedio,
                colEstado, colAvisos);
        tabla.setPlaceholder(new Label("Elija un PDF y pulse \"Leer PDF\"."));
        cancelarButton.setDisable(true);
        guardarButton.setDisable(true);
    }

    private TableColumn<FilaLote, String> texto(String titulo, java.util.function.Function<FilaLote, String> valor,
                                                  double ancho) {
        TableColumn<FilaLote, String> columna = new TableColumn<>(titulo);
        columna.setCellValueFactory(d -> new ReadOnlyStringWrapper(valor.apply(d.getValue())));
        columna.setPrefWidth(ancho);
        return columna;
    }

    // ---- lectura del PDF ---------------------------------------------------------------

    @FXML
    public void onElegirPdf() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar PDF con los reportes");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF", "*.pdf"));
        File archivo = chooser.showOpenDialog(tabla.getScene().getWindow());
        if (archivo != null) {
            pdf = archivo;
            archivoLabel.setText(archivo.getName());
        }
    }

    @FXML
    public void onLeer() {
        if (pdf == null) {
            mostrarAdvertencia("Elija primero el PDF.");
            return;
        }
        cancelar.set(false);
        leerButton.setDisable(true);
        cancelarButton.setDisable(false);
        guardarButton.setDisable(true);
        tabla.getItems().clear();
        resultadoArea.clear();
        File archivo = pdf;

        Task<List<FilaLote>> tarea = new Task<>() {
            @Override
            protected List<FilaLote> call() {
                List<HojaLeida> hojas = lector.leer(archivo, new LectorReportesPdf.Progreso() {
                    @Override
                    public void hoja(int actual, int total) {
                        updateProgress(actual - 1, total);
                        updateMessage("Leyendo hoja " + actual + " de " + total + "...");
                    }

                    @Override
                    public boolean cancelado() {
                        return cancelar.get();
                    }
                });
                updateMessage("Identificando estudiantes, planes y cursos...");
                List<Propuesta> propuestas = resolutor.proponerTodos(hojas.stream().map(HojaLeida::reporte).toList());
                List<FilaLote> filas = new ArrayList<>();
                for (int i = 0; i < hojas.size(); i++) {
                    filas.add(new FilaLote(hojas.get(i), propuestas.get(i)));
                }
                return filas;
            }
        };
        progreso.progressProperty().bind(tarea.progressProperty());
        progresoLabel.textProperty().bind(tarea.messageProperty());
        tarea.setOnSucceeded(e -> {
            terminarLectura();
            tabla.getItems().setAll(tarea.getValue());
            actualizarResumen();
            if (cancelar.get()) {
                resultadoArea.setText("Lectura cancelada: se muestran las hojas leidas hasta ese momento.");
            }
        });
        tarea.setOnFailed(e -> {
            terminarLectura();
            mostrarAdvertencia(tarea.getException() instanceof SigfaException se ? se.getMessage()
                    : "No se pudo leer el PDF: " + tarea.getException().getMessage());
        });
        Thread hilo = new Thread(tarea, "sigfa-ocr-lote");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void terminarLectura() {
        progreso.progressProperty().unbind();
        progresoLabel.textProperty().unbind();
        progreso.setProgress(0);
        progresoLabel.setText("");
        leerButton.setDisable(false);
        cancelarButton.setDisable(true);
    }

    @FXML
    public void onCancelar() {
        cancelar.set(true);
        cancelarButton.setDisable(true);
        progresoLabel.textProperty().unbind();
        progresoLabel.setText("Cancelando al terminar la hoja actual...");
    }

    // ---- revision y guardado ---------------------------------------------------------------

    @FXML
    public void onMarcarListas() {
        tabla.getItems().forEach(f -> f.marcada.set(LISTO.equals(f.estado.get())));
        actualizarResumen();
    }

    @FXML
    public void onDesmarcarTodas() {
        tabla.getItems().forEach(f -> f.marcada.set(false));
        actualizarResumen();
    }

    /** Abre la hoja seleccionada en la pantalla de un estudiante para corregirla; al volver, la lista sigue igual. */
    @FXML
    public void onRevisar() {
        FilaLote fila = tabla.getSelectionModel().getSelectedItem();
        if (fila == null) {
            mostrarAdvertencia("Seleccione una hoja de la lista.");
            return;
        }
        navigationService.abrirVista("/fxml/ocr/importar-reporte.fxml", "Revisar hoja " + fila.hoja.numero(),
                controlador -> ((OcrReporteController) controlador).precargar(fila.hoja.imagen(), fila.hoja.reporte(),
                        () -> Platform.runLater(() -> {
                            fila.estado.set(GUARDADO);
                            fila.mensaje.set("Guardada desde la revision.");
                            fila.marcada.set(false);
                            actualizarResumen();
                        })));
    }

    @FXML
    public void onGuardar() {
        List<FilaLote> marcadas = tabla.getItems().stream()
                .filter(f -> f.marcada.get() && !GUARDADO.equals(f.estado.get())).toList();
        if (marcadas.isEmpty()) {
            mostrarAdvertencia("No hay hojas marcadas para guardar.");
            return;
        }
        long conAvisos = marcadas.stream().filter(f -> !LISTO.equals(f.estado.get())).count();
        String detalle = conAvisos == 0 ? "" : "\n\n" + conAvisos + " de ellas tienen avisos (REVISAR): solo se guardan "
                + "los cursos que se emparejaron con el plan.";
        Alert confirmar = new Alert(Alert.AlertType.CONFIRMATION, "Se guardaran las notas de " + marcadas.size()
                + " hoja(s). Los estudiantes nuevos se registraran primero." + detalle + "\n\n¿Continuar?",
                ButtonType.OK, ButtonType.CANCEL);
        if (confirmar.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }

        guardarButton.setDisable(true);
        leerButton.setDisable(true);
        Task<String> tarea = new Task<>() {
            @Override
            protected String call() {
                int guardadas = 0;
                int nuevos = 0;
                List<String> errores = new ArrayList<>();
                for (int i = 0; i < marcadas.size(); i++) {
                    FilaLote fila = marcadas.get(i);
                    updateMessage("Guardando hoja " + fila.hoja.numero() + " (" + (i + 1) + " de " + marcadas.size() + ")...");
                    updateProgress(i, marcadas.size());
                    try {
                        ResultadoGuardado r = resolutor.guardar(fila.propuesta);
                        guardadas++;
                        nuevos += r.estudianteNuevo() ? 1 : 0;
                        Platform.runLater(() -> {
                            fila.estado.set(GUARDADO);
                            fila.mensaje.set(r.notasGuardadas() + " nota(s) guardada(s)"
                                    + (r.estudianteNuevo() ? "; estudiante registrado." : "."));
                            fila.marcada.set(false);
                        });
                    } catch (SigfaException e) {
                        errores.add("Hoja " + fila.hoja.numero() + ": " + e.getMessage());
                        Platform.runLater(() -> {
                            fila.estado.set(ERROR);
                            fila.mensaje.set(e.getMessage());
                        });
                    }
                }
                StringBuilder texto = new StringBuilder();
                texto.append("Guardadas: ").append(guardadas).append(" hoja(s) (").append(nuevos)
                        .append(" estudiante(s) nuevo(s)) | Con error: ").append(errores.size()).append('\n');
                errores.forEach(err -> texto.append("  ").append(err).append('\n'));
                return texto.toString();
            }
        };
        progreso.progressProperty().bind(tarea.progressProperty());
        progresoLabel.textProperty().bind(tarea.messageProperty());
        tarea.setOnSucceeded(e -> {
            terminarLectura();
            resultadoArea.setText(tarea.getValue());
            actualizarResumen();
        });
        tarea.setOnFailed(e -> {
            terminarLectura();
            actualizarResumen();
            mostrarAdvertencia("No se pudo completar el guardado: " + tarea.getException().getMessage());
        });
        Thread hilo = new Thread(tarea, "sigfa-ocr-lote-guardar");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void actualizarResumen() {
        List<FilaLote> filas = tabla.getItems();
        long listas = filas.stream().filter(f -> LISTO.equals(f.estado.get())).count();
        long revisar = filas.stream().filter(f -> REVISAR.equals(f.estado.get())).count();
        long guardadas = filas.stream().filter(f -> GUARDADO.equals(f.estado.get())).count();
        long marcadas = filas.stream().filter(f -> f.marcada.get()).count();
        resumenLabel.setText(filas.size() + " hoja(s): " + listas + " lista(s), " + revisar + " por revisar, "
                + guardadas + " guardada(s) | Marcadas: " + marcadas);
        guardarButton.setDisable(marcadas == 0);
    }

    @FXML
    public void onCerrar() {
        tabla.fireEvent(new CerrarVistaEvent());
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }

    /** Una hoja del PDF en la lista: lo leido, la propuesta del sistema y su estado actual. */
    static final class FilaLote {
        final HojaLeida hoja;
        final Propuesta propuesta;
        final BooleanProperty marcada;
        final StringProperty estado;
        final StringProperty mensaje;

        FilaLote(HojaLeida hoja, Propuesta propuesta) {
            this.hoja = hoja;
            this.propuesta = propuesta;
            this.estado = new SimpleStringProperty(propuesta.estado() == Estado.LISTO ? LISTO : REVISAR);
            this.marcada = new SimpleBooleanProperty(propuesta.estado() == Estado.LISTO);
            // Lo que bloquea (avisos) va primero; si no hay, se muestra la informacion (p.ej. "el ciclo se dedujo").
            this.mensaje = new SimpleStringProperty(String.join("\n",
                    propuesta.avisos().isEmpty() ? propuesta.notas() : propuesta.avisos()));
        }

        String estudiante() {
            if (propuesta.matricula() == null && propuesta.apellidoPaterno() == null) {
                return "(no se leyo)";
            }
            String materno = propuesta.apellidoMaterno() == null ? "" : " " + propuesta.apellidoMaterno();
            return (propuesta.apellidoPaterno() == null ? "?" : propuesta.apellidoPaterno()) + materno + ", "
                    + (propuesta.nombres() == null ? "?" : propuesta.nombres()) + (propuesta.esNuevo() ? "  (nuevo)" : "");
        }

        String destino() {
            return (propuesta.plan() == null ? "?" : propuesta.plan().getCodigo()) + " / "
                    + (propuesta.ciclo() == null ? "?" : propuesta.ciclo().getNombre()) + " / "
                    + (propuesta.periodo() == null ? "?" : propuesta.periodo().getNombre());
        }

        String promedios() {
            String calculado = propuesta.promedioCalculado() == null ? "-" : String.format("%.2f", propuesta.promedioCalculado());
            String impreso = propuesta.promedioImpreso() == null ? "-" : String.format("%.2f", propuesta.promedioImpreso());
            return calculado + " / " + impreso;
        }
    }
}
