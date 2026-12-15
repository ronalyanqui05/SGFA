package pe.edu.sigfa.ocr.service;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import javax.imageio.ImageIO;

import net.sourceforge.tess4j.ITessAPI;
import net.sourceforge.tess4j.ITesseract;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import net.sourceforge.tess4j.Word;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;

/**
 * OCR local y offline (Tesseract via Tess4J, ver ADR 0001: sin servicio en
 * la nube). No interpreta el texto reconocido -- eso lo hacen
 * {@link ExtractorDatosEstudiante} y {@link ReconocedorFilasNotas}; este
 * servicio solo convierte una imagen o PDF escaneado en texto crudo.
 *
 * <p>Tesseract necesita los archivos ".traineddata" en una ruta real de
 * disco (no puede leerlos desde dentro del jar). Se embebe
 * {@code spa.traineddata} como recurso y, la primera vez que se usa, se
 * copia a {@code sigfa.tessdata-dir} (ver AppPaths/SigfaEnvironmentPostProcessor) --
 * mismo patron de "copiar un recurso embebido a disco una sola vez" que
 * usa el resto de la app para sus archivos de configuracion.</p>
 */
@Component
public class OcrService {

    private static final String IDIOMA = "spa";
    private static final float RESOLUCION_PDF_DPI = 300f;

    private final Path tessdataDir;
    private volatile boolean tessdataListo;

    public OcrService(@Value("${sigfa.tessdata-dir}") String tessdataDir) {
        this.tessdataDir = Path.of(tessdataDir);
    }

    /** Reconoce el texto de una imagen (PNG/JPG/...). */
    public String reconocerTexto(File imagen) {
        return reconocerTexto(leerImagen(imagen));
    }

    /**
     * Igual que {@link #reconocerTexto(File)} pero sobre una imagen ya
     * cargada en memoria -- para cuando la pantalla la roto antes (las
     * fotos de celular suelen venir de costado/boca abajo sin que el EXIF
     * lo indique, ver {@link ReconocedorActa}; la UI deja girarla antes de
     * reconocer).
     */
    public String reconocerTexto(BufferedImage imagen) {
        asegurarTessdata();
        try {
            return crearMotor().doOCR(imagen).strip();
        } catch (TesseractException e) {
            throw new SigfaException("No se pudo reconocer el texto de la imagen.", e);
        }
    }

    /** Reconoce el texto de todas las paginas de un PDF, rasterizadas a imagen. */
    public String reconocerTextoPdf(File pdf) {
        asegurarTessdata();
        ITesseract motor = crearMotor();
        StringBuilder texto = new StringBuilder();
        try (PDDocument documento = PDDocument.load(pdf)) {
            PDFRenderer renderer = new PDFRenderer(documento);
            for (int pagina = 0; pagina < documento.getNumberOfPages(); pagina++) {
                BufferedImage imagenPagina = renderer.renderImageWithDPI(pagina, RESOLUCION_PDF_DPI);
                if (!texto.isEmpty()) {
                    texto.append('\n');
                }
                texto.append(motor.doOCR(imagenPagina).strip());
            }
        } catch (IOException e) {
            throw new SigfaException("No se pudo leer el PDF.", e);
        } catch (TesseractException e) {
            throw new SigfaException("No se pudo reconocer el texto del PDF.", e);
        }
        return texto.toString().strip();
    }

    /**
     * Reconoce las palabras de una imagen junto a su posicion (pixeles),
     * para reconstruir tablas/grillas por coordenadas en vez de texto
     * corrido -- ver {@link ReconocedorActa}. Solo imagenes: para un PDF,
     * rasterizar primero cada pagina (ver {@link #reconocerTextoPdf}) y
     * llamar a este metodo por pagina.
     */
    public List<PalabraReconocida> reconocerPalabras(File imagen) {
        return reconocerPalabras(leerImagen(imagen));
    }

    /** Igual que {@link #reconocerPalabras(File)} pero sobre una imagen ya cargada/rotada en memoria. */
    public List<PalabraReconocida> reconocerPalabras(BufferedImage imagen) {
        asegurarTessdata();
        List<Word> palabras = crearMotor().getWords(imagen, ITessAPI.TessPageIteratorLevel.RIL_WORD);
        return aPalabrasReconocidas(palabras);
    }

    /**
     * Igual que {@link #reconocerPalabras(BufferedImage)} pero para fotos de documentos con tabla: antes de
     * reconocer, limpia la imagen (ver {@link PreprocesadorImagen}). Las coordenadas devueltas son las de la
     * imagen ya ampliada, que es lo que necesita el interprete de tablas (solo usa posiciones relativas).
     */
    public List<PalabraReconocida> reconocerPalabrasTabla(BufferedImage imagen) {
        return reconocerPalabras(PreprocesadorImagen.paraTabla(imagen));
    }

    /** Gira una imagen en multiplos de 90 grados en sentido horario (0/90/180/270), para corregir fotos tomadas de costado. */
    public BufferedImage rotar(BufferedImage imagen, int grados) {
        int g = ((grados % 360) + 360) % 360;
        if (g == 0) {
            return imagen;
        }
        int ancho = imagen.getWidth();
        int alto = imagen.getHeight();
        boolean intercambiaEjes = g == 90 || g == 270;
        BufferedImage rotada = new BufferedImage(intercambiaEjes ? alto : ancho, intercambiaEjes ? ancho : alto,
                imagen.getType() == 0 ? BufferedImage.TYPE_INT_RGB : imagen.getType());
        // Se lleva la esquina superior izquierda a donde le toca y se gira alrededor de ella: el resultado
        // ocupa exactamente el nuevo rectangulo (sin franjas ni recortes).
        java.awt.geom.AffineTransform transformacion = new java.awt.geom.AffineTransform();
        switch (g) {
            case 90 -> transformacion.translate(alto, 0);
            case 180 -> transformacion.translate(ancho, alto);
            case 270 -> transformacion.translate(0, ancho);
            default -> { }
        }
        transformacion.rotate(Math.toRadians(g));
        java.awt.Graphics2D g2 = rotada.createGraphics();
        g2.drawImage(imagen, transformacion, null);
        g2.dispose();
        return rotada;
    }

    private BufferedImage leerImagen(File imagen) {
        try {
            BufferedImage buffer = ImageIO.read(imagen);
            if (buffer == null) {
                throw new SigfaException("El archivo seleccionado no es una imagen valida.");
            }
            return buffer;
        } catch (IOException e) {
            throw new SigfaException("No se pudo leer la imagen.", e);
        }
    }

    private List<PalabraReconocida> aPalabrasReconocidas(List<Word> palabras) {
        return palabras.stream()
                .map(w -> new PalabraReconocida(w.getText().strip(), w.getBoundingBox().x, w.getBoundingBox().y,
                        w.getBoundingBox().width, w.getBoundingBox().height))
                .filter(p -> !p.texto().isEmpty())
                .toList();
    }

    /** Igual que {@link #reconocerPalabras(File)} pero para cada pagina de un PDF. */
    public List<List<PalabraReconocida>> reconocerPalabrasPdf(File pdf) {
        asegurarTessdata();
        ITesseract motor = crearMotor();
        List<List<PalabraReconocida>> paginas = new java.util.ArrayList<>();
        try (PDDocument documento = PDDocument.load(pdf)) {
            PDFRenderer renderer = new PDFRenderer(documento);
            for (int pagina = 0; pagina < documento.getNumberOfPages(); pagina++) {
                BufferedImage imagenPagina = renderer.renderImageWithDPI(pagina, RESOLUCION_PDF_DPI);
                List<Word> palabras = motor.getWords(imagenPagina, ITessAPI.TessPageIteratorLevel.RIL_WORD);
                paginas.add(aPalabrasReconocidas(palabras));
            }
        } catch (IOException e) {
            throw new SigfaException("No se pudo leer el PDF.", e);
        }
        return paginas;
    }

    /** Reconoce el texto de una imagen o un PDF segun la extension del archivo. */
    public String reconocerTexto(Path archivo) {
        String nombre = archivo.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        File file = archivo.toFile();
        return nombre.endsWith(".pdf") ? reconocerTextoPdf(file) : reconocerTexto(file);
    }

    private ITesseract crearMotor() {
        Tesseract motor = new Tesseract();
        motor.setDatapath(tessdataDir.toString());
        motor.setLanguage(IDIOMA);
        return motor;
    }

    private void asegurarTessdata() {
        if (tessdataListo) {
            return;
        }
        synchronized (this) {
            if (tessdataListo) {
                return;
            }
            Path destino = tessdataDir.resolve(IDIOMA + ".traineddata");
            if (!Files.exists(destino)) {
                try (InputStream origen = getClass().getResourceAsStream("/tessdata/" + IDIOMA + ".traineddata")) {
                    if (origen == null) {
                        throw new SigfaException(
                                "Falta el archivo de idioma de OCR (" + IDIOMA + ".traineddata) en la instalacion.");
                    }
                    Files.copy(origen, destino, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e) {
                    throw new UncheckedIOException(
                            "No se pudo preparar el archivo de idioma de OCR en " + destino, e);
                }
            }
            tessdataListo = true;
        }
    }
}
