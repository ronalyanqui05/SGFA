package pe.edu.sigfa.shell;

import java.awt.image.BufferedImage;
import java.awt.print.PrinterJob;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.ToolBar;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.effect.DropShadow;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.util.Duration;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.printing.PDFPageable;
import org.apache.pdfbox.rendering.PDFRenderer;

/**
 * Visor de PDF nativo de JavaFX (reemplaza a {@code JRViewer}, que es Swing incrustado con {@code SwingNode}: con el
 * escalado de pantalla de Windows se recortaba la barra de herramientas y se desfasaba la pagina). Muestra todas las
 * paginas en un solo desplazamiento continuo y trae su propia barra: guardar una copia, imprimir, ir a la primera,
 * anterior, siguiente o ultima pagina (o a una concreta), acercar, alejar, y ajustar al ancho o a la pagina completa.
 * Ctrl + rueda del raton hace zoom, Ctrl+P imprime y Ctrl+S guarda.
 *
 * <p>Las paginas se dibujan en un hilo aparte (la primera aparece enseguida) y a la resolucion real de la pantalla, asi
 * que el texto se ve nitido incluso con escalado del 125% o 150%.</p>
 */
public class VisorPdf extends BorderPane {

    private static final double PX_POR_PT = 96.0 / 72.0;
    private static final double[] NIVELES = {0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 4.0};
    private static final String AJUSTAR_ANCHO = "Ajustar al ancho";
    private static final String PAGINA_COMPLETA = "Pagina completa";

    private final ScrollPane desplazamiento = new ScrollPane();
    private final VBox paginasBox = new VBox(14);
    private final Label totalLabel = new Label("de 0");
    private final TextField paginaField = new TextField("0");
    private final ComboBox<String> zoomCombo = new ComboBox<>();
    private final Button guardarButton = new Button("Guardar PDF");
    private final Button imprimirButton = new Button("Imprimir");
    private final Button primeraButton = new Button("⏮");
    private final Button anteriorButton = new Button("◀");
    private final Button siguienteButton = new Button("▶");
    private final Button ultimaButton = new Button("⏭");
    private final ExecutorService hilo = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sigfa-visor-pdf");
        t.setDaemon(true);
        return t;
    });
    private final PauseTransition reajuste = new PauseTransition(Duration.millis(180));

    private PDDocument documento;
    private PDFRenderer renderizador;
    private byte[] bytes;
    private String nombreSugerido = "documento.pdf";
    private final List<StackPane> marcos = new ArrayList<>();
    private double zoom = 1.0;
    private String modoZoom = AJUSTAR_ANCHO;
    private int generacion;
    private int paginaActual = 1;
    private boolean actualizandoCampos;

    public VisorPdf() {
        getStyleClass().add("visor-pdf");
        setTop(barra());
        paginasBox.setAlignment(Pos.TOP_CENTER);
        paginasBox.setPadding(new Insets(16));
        desplazamiento.setContent(paginasBox);
        desplazamiento.setPannable(true);
        desplazamiento.setFitToWidth(false);
        desplazamiento.setStyle("-fx-background-color: #8d98a8;");
        paginasBox.setStyle("-fx-background-color: #8d98a8;");
        setCenter(desplazamiento);

        // el ancho del area cambia al redimensionar la ventana: en "ajustar al ancho" se vuelven a dibujar las paginas
        desplazamiento.viewportBoundsProperty().addListener((obs, antes, ahora) -> {
            if (documento != null && (AJUSTAR_ANCHO.equals(modoZoom) || PAGINA_COMPLETA.equals(modoZoom))
                    && (antes == null || Math.abs(antes.getWidth() - ahora.getWidth()) > 6
                    || Math.abs(antes.getHeight() - ahora.getHeight()) > 6)) {
                reajuste.playFromStart();
            }
        });
        reajuste.setOnFinished(e -> renderizar());
        desplazamiento.vvalueProperty().addListener((obs, antes, ahora) -> actualizarPaginaActual());
        // Ctrl + rueda = zoom (la rueda sola desplaza)
        desplazamiento.addEventFilter(javafx.scene.input.ScrollEvent.SCROLL, e -> {
            if (e.isControlDown() && e.getDeltaY() != 0) {
                if (e.getDeltaY() > 0) {
                    acercar();
                } else {
                    alejar();
                }
                e.consume();
            }
        });
        sceneProperty().addListener((obs, antes, escena) -> {
            if (escena != null) {
                escena.getAccelerators().put(new KeyCodeCombination(KeyCode.P, KeyCombination.CONTROL_DOWN), this::imprimir);
                escena.getAccelerators().put(new KeyCodeCombination(KeyCode.S, KeyCombination.CONTROL_DOWN), this::guardar);
            }
        });
        actualizarEstadoControles();
    }

    private ToolBar barra() {
        guardarButton.setOnAction(e -> guardar());
        imprimirButton.setOnAction(e -> imprimir());
        primeraButton.setOnAction(e -> irAPagina(1));
        anteriorButton.setOnAction(e -> irAPagina(paginaActual - 1));
        siguienteButton.setOnAction(e -> irAPagina(paginaActual + 1));
        ultimaButton.setOnAction(e -> irAPagina(paginas()));
        for (Button b : List.of(primeraButton, anteriorButton, siguienteButton, ultimaButton)) {
            b.setMinWidth(34);
        }
        paginaField.setPrefColumnCount(3);
        paginaField.setAlignment(Pos.CENTER);
        paginaField.setOnAction(e -> {
            try {
                irAPagina(Integer.parseInt(paginaField.getText().trim()));
            } catch (NumberFormatException ex) {
                actualizarPaginaActual();
            }
        });

        Button menos = new Button("−");
        Button mas = new Button("+");
        menos.setMinWidth(34);
        mas.setMinWidth(34);
        menos.setOnAction(e -> alejar());
        mas.setOnAction(e -> acercar());
        zoomCombo.getItems().setAll(AJUSTAR_ANCHO, PAGINA_COMPLETA, "50%", "75%", "100%", "125%", "150%", "200%");
        zoomCombo.setEditable(false);
        zoomCombo.setValue(AJUSTAR_ANCHO);
        zoomCombo.setPrefWidth(150);
        zoomCombo.setOnAction(e -> {
            if (!actualizandoCampos && zoomCombo.getValue() != null) {
                aplicarModo(zoomCombo.getValue());
            }
        });

        ToolBar barra = new ToolBar(guardarButton, imprimirButton, new Separator(), primeraButton, anteriorButton,
                new Label("Pagina"), paginaField, totalLabel, siguienteButton, ultimaButton, new Separator(), menos,
                zoomCombo, mas);
        barra.setPadding(new Insets(6, 10, 6, 10));
        return barra;
    }

    // ---------------------------------------------------------------------------------------- carga

    /**
     * Muestra un PDF.
     *
     * @param nombreSugerido nombre de archivo que se propone al guardar una copia.
     */
    public void mostrar(byte[] pdf, String nombreSugerido) {
        liberar();
        this.bytes = pdf;
        this.nombreSugerido = nombreSugerido == null || nombreSugerido.isBlank() ? "documento.pdf" : nombreSugerido;
        try {
            documento = PDDocument.load(pdf);
            renderizador = new PDFRenderer(documento);
        } catch (IOException e) {
            documento = null;
            avisar("No se pudo abrir el PDF: " + e.getMessage());
            return;
        }
        paginaActual = 1;
        modoZoom = AJUSTAR_ANCHO;
        actualizandoCampos = true;
        zoomCombo.setValue(AJUSTAR_ANCHO);
        actualizandoCampos = false;
        renderizar();
    }

    /** Libera el documento (llamar al cerrar la pantalla). */
    public void liberar() {
        generacion++;
        synchronized (this) {
            if (documento != null) {
                try {
                    documento.close();
                } catch (IOException ignorada) {
                    // ya no se usa
                }
            }
            documento = null;
            renderizador = null;
        }
        paginasBox.getChildren().clear();
        marcos.clear();
        actualizarEstadoControles();
    }

    // ---------------------------------------------------------------------------------------- dibujo

    private double anchoPaginaPt(int indice) {
        PDPage p = documento.getPage(indice);
        PDRectangle caja = p.getCropBox();
        int giro = ((p.getRotation() % 360) + 360) % 360;
        return giro == 90 || giro == 270 ? caja.getHeight() : caja.getWidth();
    }

    private double altoPaginaPt(int indice) {
        PDPage p = documento.getPage(indice);
        PDRectangle caja = p.getCropBox();
        int giro = ((p.getRotation() % 360) + 360) % 360;
        return giro == 90 || giro == 270 ? caja.getWidth() : caja.getHeight();
    }

    /** El zoom con que se dibuja ahora: el fijo, o el que hace caber la pagina en el ancho (o en la pantalla). */
    private double zoomEfectivo() {
        if (documento == null) {
            return 1.0;
        }
        double ancho = desplazamiento.getViewportBounds().getWidth() - 44;
        double alto = desplazamiento.getViewportBounds().getHeight() - 36;
        if (AJUSTAR_ANCHO.equals(modoZoom) && ancho > 100) {
            double mayor = 0;
            for (int i = 0; i < documento.getNumberOfPages(); i++) {
                mayor = Math.max(mayor, anchoPaginaPt(i));
            }
            return limitar(ancho / (mayor * PX_POR_PT));
        }
        if (PAGINA_COMPLETA.equals(modoZoom) && ancho > 100 && alto > 100) {
            double mayorAncho = 0;
            double mayorAlto = 0;
            for (int i = 0; i < documento.getNumberOfPages(); i++) {
                mayorAncho = Math.max(mayorAncho, anchoPaginaPt(i));
                mayorAlto = Math.max(mayorAlto, altoPaginaPt(i));
            }
            return limitar(Math.min(ancho / (mayorAncho * PX_POR_PT), alto / (mayorAlto * PX_POR_PT)));
        }
        return AJUSTAR_ANCHO.equals(modoZoom) || PAGINA_COMPLETA.equals(modoZoom) ? 1.0 : zoom;
    }

    private static double limitar(double z) {
        return Math.max(0.25, Math.min(4.0, z));
    }

    private void renderizar() {
        if (documento == null) {
            return;
        }
        int gen = ++generacion;
        double z = zoomEfectivo();
        zoom = z;
        double escalaPantalla = Math.max(1.0, Screen.getPrimary().getOutputScaleX());
        double vvalue = desplazamiento.getVvalue();

        paginasBox.getChildren().clear();
        marcos.clear();
        List<ImageView> vistas = new ArrayList<>();
        for (int i = 0; i < documento.getNumberOfPages(); i++) {
            double ancho = anchoPaginaPt(i) * PX_POR_PT * z;
            double alto = altoPaginaPt(i) * PX_POR_PT * z;
            ImageView vista = new ImageView();
            vista.setFitWidth(ancho);
            vista.setFitHeight(alto);
            vista.setSmooth(true);
            StackPane marco = new StackPane(vista);
            marco.setMinSize(ancho, alto);
            marco.setPrefSize(ancho, alto);
            marco.setMaxSize(ancho, alto);
            marco.setStyle("-fx-background-color: white;");
            marco.setEffect(new DropShadow(10, 0, 2, Color.rgb(0, 0, 0, 0.35)));
            marcos.add(marco);
            vistas.add(vista);
            paginasBox.getChildren().add(marco);
        }
        zoomCombo.setTooltip(new javafx.scene.control.Tooltip("Zoom actual: " + Math.round(z * 100) + "%"));
        actualizarEstadoControles();
        desplazamiento.setVvalue(vvalue);

        final PDFRenderer r = renderizador;
        final PDDocument doc = documento;
        hilo.submit(() -> {
            for (int i = 0; i < vistas.size(); i++) {
                if (gen != generacion) {
                    return;
                }
                try {
                    BufferedImage img;
                    synchronized (VisorPdf.this) {
                        if (gen != generacion || doc != documento) {
                            return;
                        }
                        img = r.renderImage(i, (float) (z * PX_POR_PT * escalaPantalla));
                    }
                    Image fx = SwingFXUtils.toFXImage(img, null);
                    int indice = i;
                    Platform.runLater(() -> {
                        if (gen == generacion) {
                            vistas.get(indice).setImage(fx);
                        }
                    });
                } catch (IOException | RuntimeException e) {
                    return;   // una pagina que no se pudo dibujar queda en blanco; el resto sigue
                }
            }
        });
    }

    // ---------------------------------------------------------------------------------------- zoom y paginas

    public int paginas() {
        return marcos.size();
    }

    public int paginaActual() {
        return paginaActual;
    }

    /** El zoom con que se estan dibujando las paginas (1.0 = 100%). */
    public double zoom() {
        return zoom;
    }

    public void acercar() {
        cambiarNivel(true);
    }

    public void alejar() {
        cambiarNivel(false);
    }

    private void cambiarNivel(boolean subir) {
        if (documento == null) {
            return;
        }
        double actual = zoomEfectivo();
        double nuevo = actual;
        if (subir) {
            for (double n : NIVELES) {
                if (n > actual + 0.01) {
                    nuevo = n;
                    break;
                }
            }
        } else {
            for (int i = NIVELES.length - 1; i >= 0; i--) {
                if (NIVELES[i] < actual - 0.01) {
                    nuevo = NIVELES[i];
                    break;
                }
            }
        }
        modoZoom = "FIJO";
        zoom = nuevo;
        actualizandoCampos = true;
        zoomCombo.setValue(Math.round(nuevo * 100) + "%");
        actualizandoCampos = false;
        renderizar();
    }

    /** @param modo "Ajustar al ancho", "Pagina completa" o un porcentaje como "125%". */
    public void aplicarModo(String modo) {
        if (AJUSTAR_ANCHO.equals(modo) || PAGINA_COMPLETA.equals(modo)) {
            modoZoom = modo;
        } else {
            try {
                zoom = limitar(Double.parseDouble(modo.replace("%", "").trim()) / 100.0);
                modoZoom = "FIJO";
            } catch (NumberFormatException e) {
                return;
            }
        }
        renderizar();
    }

    public void irAPagina(int numero) {
        if (marcos.isEmpty()) {
            return;
        }
        int destino = Math.max(1, Math.min(marcos.size(), numero));
        Platform.runLater(() -> {
            desplazamiento.layout();
            double contenido = paginasBox.getHeight();
            double visible = desplazamiento.getViewportBounds().getHeight();
            double y = marcos.get(destino - 1).getBoundsInParent().getMinY() - 8;
            double rango = Math.max(1, contenido - visible);
            desplazamiento.setVvalue(Math.max(0, Math.min(1, y / rango)));
            paginaActual = destino;
            actualizarEstadoControles();
        });
    }

    private void actualizarPaginaActual() {
        if (marcos.isEmpty()) {
            return;
        }
        double rango = Math.max(1, paginasBox.getHeight() - desplazamiento.getViewportBounds().getHeight());
        double arriba = desplazamiento.getVvalue() * rango + desplazamiento.getViewportBounds().getHeight() / 3;
        int actual = 1;
        for (int i = 0; i < marcos.size(); i++) {
            if (marcos.get(i).getBoundsInParent().getMinY() <= arriba) {
                actual = i + 1;
            }
        }
        if (actual != paginaActual) {
            paginaActual = actual;
            actualizarEstadoControles();
        }
    }

    private void actualizarEstadoControles() {
        int total = marcos.size();
        actualizandoCampos = true;
        paginaField.setText(String.valueOf(total == 0 ? 0 : paginaActual));
        totalLabel.setText("de " + total);
        actualizandoCampos = false;
        boolean hay = total > 0;
        guardarButton.setDisable(!hay);
        imprimirButton.setDisable(!hay);
        paginaField.setDisable(!hay);
        zoomCombo.setDisable(!hay);
        primeraButton.setDisable(!hay || paginaActual <= 1);
        anteriorButton.setDisable(!hay || paginaActual <= 1);
        siguienteButton.setDisable(!hay || paginaActual >= total);
        ultimaButton.setDisable(!hay || paginaActual >= total);
    }

    // ---------------------------------------------------------------------------------------- guardar e imprimir

    private void guardar() {
        if (bytes == null || getScene() == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Guardar una copia del PDF");
        chooser.setInitialFileName(nombreSugerido);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF", "*.pdf"));
        File destino = chooser.showSaveDialog(getScene().getWindow());
        if (destino == null) {
            return;
        }
        try {
            Files.write(destino.toPath(), bytes);
        } catch (IOException e) {
            avisar("No se pudo guardar el archivo: " + e.getMessage());
        }
    }

    /** Abre el cuadro de impresion del sistema (en otro hilo, para no congelar la ventana mientras se elige la impresora). */
    private void imprimir() {
        final PDDocument doc = documento;
        if (doc == null) {
            return;
        }
        final String trabajo = nombreSugerido;
        Thread t = new Thread(() -> {
            try {
                PrinterJob job = PrinterJob.getPrinterJob();
                job.setJobName(trabajo);
                synchronized (VisorPdf.this) {
                    job.setPageable(new PDFPageable(doc));
                }
                if (job.printDialog()) {
                    synchronized (VisorPdf.this) {
                        job.print();
                    }
                }
            } catch (Exception e) {
                Platform.runLater(() -> avisar("No se pudo imprimir: " + e.getMessage()));
            }
        }, "sigfa-imprimir-pdf");
        t.setDaemon(true);
        t.start();
    }

    private void avisar(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }
}
