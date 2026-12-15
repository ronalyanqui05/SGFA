package pe.edu.sigfa.importacion.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BiFunction;

import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextArea;
import javafx.stage.FileChooser;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.importacion.service.ErrorImportacion;
import pe.edu.sigfa.importacion.service.ImportacionEstudiantesService;
import pe.edu.sigfa.importacion.service.ImportacionNotasService;
import pe.edu.sigfa.importacion.service.PlantillaExcelService;
import pe.edu.sigfa.importacion.service.ProgresoImportacion;
import pe.edu.sigfa.importacion.service.ResultadoImportacion;
import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.shell.NavigationService;

/**
 * Pantalla de importacion masiva (Fase 13: Excel; luego OCR): tres flujos
 * independientes (estudiantes desde Excel, notas/historico desde Excel,
 * notas desde una imagen/PDF escaneado via OCR) que comparten el mismo
 * patron de "elegir archivo -> ver resultado fila por fila", ver
 * ImportacionEstudiantesService / ImportacionNotasService / OcrService
 * para el detalle de cada flujo.
 */
@Component
public class ImportacionController {

    private final ImportacionEstudiantesService importacionEstudiantesService;
    private final ImportacionNotasService importacionNotasService;
    private final PlantillaExcelService plantillaExcelService;
    private final NavigationService navigationService;

    @FXML
    private TextArea resultadoEstudiantes;
    @FXML
    private TextArea resultadoNotas;
    @FXML
    private ProgressBar barraEstudiantes;
    @FXML
    private Label estadoEstudiantes;
    @FXML
    private ProgressBar barraNotas;
    @FXML
    private Label estadoNotas;
    @FXML
    private Button botonImportarEstudiantes;
    @FXML
    private Button botonImportarNotas;

    public ImportacionController(ImportacionEstudiantesService importacionEstudiantesService,
                                  ImportacionNotasService importacionNotasService,
                                  PlantillaExcelService plantillaExcelService, NavigationService navigationService) {
        this.importacionEstudiantesService = importacionEstudiantesService;
        this.importacionNotasService = importacionNotasService;
        this.plantillaExcelService = plantillaExcelService;
        this.navigationService = navigationService;
    }

    @FXML
    public void onImportarReporteOcr() {
        navigationService.abrirVista("/fxml/ocr/importar-reporte.fxml", "Importar reporte de calificaciones (OCR)");
    }

    @FXML
    public void onImportarReportesLoteOcr() {
        navigationService.abrirVista("/fxml/ocr/importar-reportes-lote.fxml", "Importar PDF con varios reportes (OCR)");
    }

    @FXML
    public void onImportarActaOcr() {
        navigationService.abrirVista("/fxml/ocr/importar-acta.fxml", "Importar acta consolidada (OCR)");
    }

    @FXML
    public void onDescargarPlantillaEstudiantes() {
        elegirDestino("plantilla_estudiantes.xlsx").ifPresent(destino -> {
            try {
                plantillaExcelService.escribirPlantillaEstudiantes(destino);
                mostrarInfo("Plantilla guardada en:\n" + destino);
            } catch (SigfaException e) {
                mostrarAdvertencia(e.getMessage());
            }
        });
    }

    @FXML
    public void onImportarEstudiantes() {
        importarEnSegundoPlano(importacionEstudiantesService::importar, barraEstudiantes, estadoEstudiantes,
                botonImportarEstudiantes, resultadoEstudiantes);
    }

    @FXML
    public void onDescargarPlantillaNotas() {
        elegirDestino("plantilla_notas.xlsx").ifPresent(destino -> {
            try {
                plantillaExcelService.escribirPlantillaNotas(destino);
                mostrarInfo("Plantilla guardada en:\n" + destino);
            } catch (SigfaException e) {
                mostrarAdvertencia(e.getMessage());
            }
        });
    }

    @FXML
    public void onImportarNotas() {
        importarEnSegundoPlano(importacionNotasService::importar, barraNotas, estadoNotas,
                botonImportarNotas, resultadoNotas);
    }

    /**
     * Importar puede tardar minutos con archivos grandes: se hace en un hilo aparte para que la ventana no se
     * congele, y la barra muestra el avance. Mientras corre, el boton queda deshabilitado (una sola importacion a la
     * vez por flujo).
     */
    private void importarEnSegundoPlano(BiFunction<Path, ProgresoImportacion, ResultadoImportacion> importacion,
                                        ProgressBar barra, Label estado, Button boton, TextArea salida) {
        elegirOrigen().ifPresent(archivo -> {
            Task<ResultadoImportacion> tarea = new Task<>() {
                @Override
                protected ResultadoImportacion call() {
                    return importacion.apply(archivo, (fraccion, mensaje) -> {
                        updateProgress(fraccion, 1.0);
                        updateMessage(mensaje);
                    });
                }
            };
            barra.progressProperty().bind(tarea.progressProperty());
            estado.textProperty().bind(tarea.messageProperty());
            barra.setVisible(true);
            barra.setManaged(true);
            estado.setVisible(true);
            estado.setManaged(true);
            boton.setDisable(true);
            salida.clear();

            Runnable terminar = () -> {
                barra.progressProperty().unbind();
                estado.textProperty().unbind();
                barra.setVisible(false);
                barra.setManaged(false);
                estado.setVisible(false);
                estado.setManaged(false);
                boton.setDisable(false);
            };
            tarea.setOnSucceeded(e -> {
                terminar.run();
                salida.setText(formatear(tarea.getValue()));
            });
            tarea.setOnFailed(e -> {
                terminar.run();
                Throwable causa = tarea.getException();
                mostrarAdvertencia(causa instanceof SigfaException
                        ? causa.getMessage()
                        : "La importacion fallo: " + (causa != null ? causa.getMessage() : "error desconocido"));
            });

            Thread hilo = new Thread(tarea, "sigfa-importacion");
            hilo.setDaemon(true);
            hilo.start();
        });
    }

    @FXML
    public void onCerrar() {
        resultadoEstudiantes.fireEvent(new CerrarVistaEvent());
    }

    private String formatear(ResultadoImportacion resultado) {
        StringBuilder texto = new StringBuilder();
        texto.append("Filas procesadas: ").append(resultado.totalFilas())
                .append(" | Exitosas: ").append(resultado.exitosas())
                .append(" | Con error: ").append(resultado.errores().size())
                .append('\n');
        List<ErrorImportacion> errores = resultado.errores();
        if (!errores.isEmpty()) {
            texto.append('\n');
            for (ErrorImportacion error : errores) {
                texto.append("Fila ").append(error.fila()).append(": ").append(error.mensaje()).append('\n');
            }
        }
        return texto.toString();
    }

    private Optional<Path> elegirDestino(String nombreSugerido) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Guardar plantilla");
        chooser.setInitialFileName(nombreSugerido);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel", "*.xlsx"));
        File archivo = chooser.showSaveDialog(resultadoEstudiantes.getScene().getWindow());
        return Optional.ofNullable(archivo).map(File::toPath);
    }

    private Optional<Path> elegirOrigen() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar archivo Excel");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel", "*.xlsx"));
        File archivo = chooser.showOpenDialog(resultadoEstudiantes.getScene().getWindow());
        return Optional.ofNullable(archivo).map(File::toPath);
    }

    private void mostrarInfo(String mensaje) {
        Alert alerta = new Alert(Alert.AlertType.INFORMATION, mensaje, ButtonType.OK);
        alerta.setHeaderText(null);
        alerta.showAndWait();
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
