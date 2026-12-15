package pe.edu.sigfa.ocr.service;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * Limpia la foto de un documento con tabla antes de pasarla a Tesseract:
 * las lineas de la grilla y las sombras del fondo hacen que el motor lea
 * cajas enormes en vez de palabras y se pierdan numeros sueltos (como las
 * notas dentro de una celda).
 *
 * <p>Pasos: ampliar (las fotos de celular traen texto de ~12 px de alto),
 * pasar a blanco/negro con umbral adaptativo por zona (tolera sombras y
 * luz despareja) y borrar las lineas largas horizontales y verticales.</p>
 */
public final class PreprocesadorImagen {

    /** Ancho minimo al que se amplia la imagen. */
    private static final int ANCHO_OBJETIVO = 2400;
    /** Un trazo de texto nunca es tan largo; una linea de tabla si (en px de la imagen ya ampliada). */
    private static final int LARGO_MINIMO_LINEA = 50;

    private PreprocesadorImagen() {
    }

    public static BufferedImage paraTabla(BufferedImage original) {
        BufferedImage base = ampliar(original);
        int ancho = base.getWidth();
        int alto = base.getHeight();
        int[] gris = aGris(base);
        boolean[] negro = umbralAdaptativo(gris, ancho, alto);
        borrarLineasLargas(negro, ancho, alto);

        BufferedImage salida = new BufferedImage(ancho, alto, BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < alto; y++) {
            for (int x = 0; x < ancho; x++) {
                salida.getRaster().setSample(x, y, 0, negro[y * ancho + x] ? 0 : 255);
            }
        }
        return salida;
    }

    private static BufferedImage ampliar(BufferedImage original) {
        if (original.getWidth() >= ANCHO_OBJETIVO) {
            return original;
        }
        double factor = (double) ANCHO_OBJETIVO / original.getWidth();
        int ancho = ANCHO_OBJETIVO;
        int alto = (int) Math.round(original.getHeight() * factor);
        BufferedImage ampliada = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = ampliada.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(original, 0, 0, ancho, alto, null);
        g.dispose();
        return ampliada;
    }

    private static int[] aGris(BufferedImage imagen) {
        int ancho = imagen.getWidth();
        int alto = imagen.getHeight();
        int[] gris = new int[ancho * alto];
        for (int y = 0; y < alto; y++) {
            for (int x = 0; x < ancho; x++) {
                int rgb = imagen.getRGB(x, y);
                gris[y * ancho + x] = (int) (0.299 * ((rgb >> 16) & 0xFF) + 0.587 * ((rgb >> 8) & 0xFF)
                        + 0.114 * (rgb & 0xFF));
            }
        }
        return gris;
    }

    /** Un pixel es tinta si es bastante mas oscuro que el promedio de su vecindad (imagen integral, O(n)). */
    private static boolean[] umbralAdaptativo(int[] gris, int ancho, int alto) {
        long[] integral = new long[(ancho + 1) * (alto + 1)];
        for (int y = 0; y < alto; y++) {
            long sumaFila = 0;
            for (int x = 0; x < ancho; x++) {
                sumaFila += gris[y * ancho + x];
                integral[(y + 1) * (ancho + 1) + (x + 1)] = integral[y * (ancho + 1) + (x + 1)] + sumaFila;
            }
        }
        int radio = Math.max(15, ancho / 40);
        boolean[] negro = new boolean[ancho * alto];
        for (int y = 0; y < alto; y++) {
            int y0 = Math.max(0, y - radio);
            int y1 = Math.min(alto, y + radio + 1);
            for (int x = 0; x < ancho; x++) {
                int x0 = Math.max(0, x - radio);
                int x1 = Math.min(ancho, x + radio + 1);
                long suma = integral[y1 * (ancho + 1) + x1] - integral[y0 * (ancho + 1) + x1]
                        - integral[y1 * (ancho + 1) + x0] + integral[y0 * (ancho + 1) + x0];
                double promedio = (double) suma / ((long) (x1 - x0) * (y1 - y0));
                negro[y * ancho + x] = gris[y * ancho + x] < promedio * 0.82;
            }
        }
        return negro;
    }

    private static void borrarLineasLargas(boolean[] negro, int ancho, int alto) {
        boolean[] aBorrar = new boolean[negro.length];
        for (int y = 0; y < alto; y++) {
            int inicio = -1;
            for (int x = 0; x <= ancho; x++) {
                boolean tinta = x < ancho && negro[y * ancho + x];
                if (tinta && inicio < 0) {
                    inicio = x;
                } else if (!tinta && inicio >= 0) {
                    if (x - inicio >= LARGO_MINIMO_LINEA) {
                        for (int i = inicio; i < x; i++) {
                            aBorrar[y * ancho + i] = true;
                        }
                    }
                    inicio = -1;
                }
            }
        }
        for (int x = 0; x < ancho; x++) {
            int inicio = -1;
            for (int y = 0; y <= alto; y++) {
                boolean tinta = y < alto && negro[y * ancho + x];
                if (tinta && inicio < 0) {
                    inicio = y;
                } else if (!tinta && inicio >= 0) {
                    if (y - inicio >= LARGO_MINIMO_LINEA) {
                        for (int i = inicio; i < y; i++) {
                            aBorrar[i * ancho + x] = true;
                        }
                    }
                    inicio = -1;
                }
            }
        }
        for (int i = 0; i < negro.length; i++) {
            if (aBorrar[i]) {
                negro[i] = false;
            }
        }
    }
}
