package pe.edu.sigfa.ocr.service;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.ocr.service.ReconocedorReporteCalificaciones.ReporteDetectado;

/**
 * Lee un PDF escaneado con muchos "Reportes de calificaciones" (una hoja = un estudiante) y devuelve, por hoja,
 * lo que el OCR reconocio. No interpreta contra la base de datos (eso lo hace {@link ResolutorReporte}) ni guarda nada.
 *
 * <p>Las fotos y escaneos suelen venir de costado o boca abajo sin que el PDF lo indique: si una hoja no se lee
 * en su orientacion original, se prueba girada 90, 270 y 180 grados y se queda con la que mejor se lee.</p>
 */
@Component
public class LectorReportesPdf {

    private static final float DPI = 300f;
    /** Ancho de la vista reducida que se guarda de cada hoja (para abrirla despues en la pantalla de revision). */
    private static final int ANCHO_VISTA = 1600;
    private static final int[] GIROS = {0, 90, 270, 180};

    private final OcrService ocrService;

    public LectorReportesPdf(OcrService ocrService) {
        this.ocrService = ocrService;
    }

    /** Aviso de avance y posibilidad de cancelar entre hoja y hoja. */
    public interface Progreso {
        void hoja(int actual, int total);

        boolean cancelado();
    }

    /**
     * @param giroGrados cuanto hubo que girar la hoja para poder leerla (0 si estaba derecha).
     * @param vista      la hoja ya girada, reducida, en JPEG.
     */
    public record HojaLeida(int numero, ReporteDetectado reporte, int giroGrados, byte[] vista) {

        public BufferedImage imagen() {
            try {
                return ImageIO.read(new ByteArrayInputStream(vista));
            } catch (IOException e) {
                throw new SigfaException("No se pudo mostrar la hoja " + numero + ".", e);
            }
        }
    }

    public List<HojaLeida> leer(File pdf, Progreso progreso) {
        List<HojaLeida> hojas = new ArrayList<>();
        try (PDDocument documento = PDDocument.load(pdf)) {
            PDFRenderer renderer = new PDFRenderer(documento);
            int total = documento.getNumberOfPages();
            for (int i = 0; i < total; i++) {
                if (progreso != null) {
                    if (progreso.cancelado()) {
                        break;
                    }
                    progreso.hoja(i + 1, total);
                }
                BufferedImage pagina = renderer.renderImageWithDPI(i, DPI);
                hojas.add(leerHoja(i + 1, pagina));
            }
        } catch (IOException e) {
            throw new SigfaException("No se pudo leer el PDF.", e);
        }
        return hojas;
    }

    HojaLeida leerHoja(int numero, BufferedImage pagina) {
        ReporteDetectado mejor = null;
        BufferedImage mejorImagen = pagina;
        int mejorGiro = 0;
        int mejorPuntaje = -1;
        for (int giro : GIROS) {
            BufferedImage orientada = ocrService.rotar(pagina, giro);
            ReporteDetectado reporte = ReconocedorReporteCalificaciones.reconocer(ocrService.reconocerPalabrasTabla(orientada));
            int puntaje = puntaje(reporte);
            if (puntaje > mejorPuntaje) {
                mejor = reporte;
                mejorImagen = orientada;
                mejorGiro = giro;
                mejorPuntaje = puntaje;
            }
            if (reporte.matricula() != null && !reporte.cursos().isEmpty()) {
                break; // ya se lee bien: no hace falta probar mas giros
            }
        }
        return new HojaLeida(numero, mejor, mejorGiro, jpegReducido(mejorImagen));
    }

    /** Cuanto "se parece a un reporte" lo leido: sirve para elegir la mejor orientacion. */
    private static int puntaje(ReporteDetectado r) {
        return (r.matricula() != null ? 3 : 0) + (r.nombres() != null ? 2 : 0) + (r.periodo() != null ? 1 : 0)
                + (r.ciclo() != null ? 1 : 0) + r.cursos().size() * 2;
    }

    private static byte[] jpegReducido(BufferedImage imagen) {
        BufferedImage reducida = imagen;
        if (imagen.getWidth() > ANCHO_VISTA) {
            int alto = (int) Math.round(imagen.getHeight() * (double) ANCHO_VISTA / imagen.getWidth());
            reducida = new BufferedImage(ANCHO_VISTA, alto, BufferedImage.TYPE_INT_RGB);
            var g = reducida.createGraphics();
            g.drawImage(imagen.getScaledInstance(ANCHO_VISTA, alto, Image.SCALE_SMOOTH), 0, 0, null);
            g.dispose();
        } else if (imagen.getType() != BufferedImage.TYPE_INT_RGB) {
            reducida = new BufferedImage(imagen.getWidth(), imagen.getHeight(), BufferedImage.TYPE_INT_RGB);
            var g = reducida.createGraphics();
            g.drawImage(imagen, 0, 0, null);
            g.dispose();
        }
        try (ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            ImageIO.write(reducida, "jpg", salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new SigfaException("No se pudo guardar la vista de la hoja.", e);
        }
    }
}
