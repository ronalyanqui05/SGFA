package pe.edu.sigfa.reporte.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.reporte.service.TablaReporte.Grupo;

/**
 * Dibuja un {@link TablaReporte} en un PDF paginado: titulo y filtros en la primera hoja, encabezado de la tabla
 * repetido en cada hoja, texto largo en varios renglones, "Pagina X de N" y fecha de emision al pie, y -si el reporte lo
 * pide- las lineas de firma al final. Horizontal cuando la tabla tiene muchas columnas (como el acta consolidada).
 */
@Component
public class ExportadorPdf {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final float MARGEN = 28;
    private static final float PIE = 26;
    private static final PDFont NORMAL = PDType1Font.HELVETICA;
    private static final PDFont NEGRITA = PDType1Font.HELVETICA_BOLD;
    private static final float[] ROJO = {0.72f, 0.10f, 0.10f};
    private static final float[] NARANJA = {0.80f, 0.42f, 0.00f};
    private static final float[] VERDE = {0.10f, 0.45f, 0.20f};
    private static final Map<String, float[]> SEMAFORO = Map.ofEntries(
            Map.entry("ALTO", ROJO), Map.entry("NO PROMUEVE", ROJO), Map.entry("Sin notas", ROJO),
            Map.entry("MEDIO", NARANJA), Map.entry("INCOMPLETO", NARANJA), Map.entry("POR DEFINIR", NARANJA),
            Map.entry("Parcial", NARANJA), Map.entry("BAJO", VERDE), Map.entry("PROMUEVE", VERDE),
            Map.entry("Completo", VERDE), Map.entry("Quinto superior", VERDE), Map.entry("Tercio superior", VERDE));

    /**
     * Datos de un documento oficial: su numero, el codigo con que se comprueba su autenticidad y el logo de la
     * institucion (puede ser null o no existir).
     */
    public record Oficial(String correlativo, String codigoVerificacion, Path logo) {
    }

    /** Version interna: sin logo ni numero, con "Reporte interno" al pie. */
    public void escribir(TablaReporte tabla, String institucion, Path destino) {
        escribir(tabla, institucion, destino, null);
    }

    /**
     * @param oficial si no es null, el documento sale como oficial: logo, numero, codigo de verificacion al pie y
     *                lineas de firma y sello al final.
     */
    public void escribir(TablaReporte tabla, String institucion, Path destino, Oficial oficial) {
        try (PDDocument doc = new PDDocument()) {
            int paginas = new Dibujo(tabla, institucion, null, oficial).dibujar();   // 1.a pasada: solo cuenta las hojas
            new Dibujo(tabla, institucion, doc, oficial).total(paginas).dibujar();
            doc.save(destino.toFile());
        } catch (IOException e) {
            throw new SigfaException("No se pudo escribir el PDF.", e);
        }
    }

    /** Quita lo que la fuente estandar no puede dibujar (la tabla puede traer cualquier texto de la base). */
    private static String limpio(String texto) {
        StringBuilder sb = new StringBuilder();
        for (char c : (texto == null ? "" : texto).toCharArray()) {
            sb.append(c >= 32 && c < 256 ? c : (c == '–' || c == '—' ? '-' : (c < 32 ? ' ' : '?')));
        }
        return sb.toString();
    }

    private static float ancho(PDFont fuente, float tam, String texto) {
        try {
            return fuente.getStringWidth(texto) / 1000f * tam;
        } catch (IOException e) {
            throw new SigfaException("No se pudo medir el texto.", e);
        }
    }

    /** Parte {@code texto} en renglones que quepan en {@code maximo} puntos; una palabra mas larga se corta. */
    private static List<String> renglones(PDFont fuente, float tam, String texto, float maximo) {
        List<String> salida = new ArrayList<>();
        StringBuilder actual = new StringBuilder();
        for (String palabra : limpio(texto).split(" ")) {
            while (ancho(fuente, tam, palabra) > maximo && palabra.length() > 1) {
                int corte = palabra.length() - 1;
                while (corte > 1 && ancho(fuente, tam, palabra.substring(0, corte)) > maximo) {
                    corte--;
                }
                if (actual.length() > 0) {
                    salida.add(actual.toString());
                    actual.setLength(0);
                }
                salida.add(palabra.substring(0, corte));
                palabra = palabra.substring(corte);
            }
            String prueba = actual.length() == 0 ? palabra : actual + " " + palabra;
            if (actual.length() > 0 && ancho(fuente, tam, prueba) > maximo) {
                salida.add(actual.toString());
                actual = new StringBuilder(palabra);
            } else {
                actual = new StringBuilder(prueba);
            }
        }
        salida.add(actual.toString());
        return salida;
    }

    /** Una pasada de dibujo; con {@code doc == null} solo calcula cuantas hojas ocupa. */
    private static final class Dibujo {
        private final TablaReporte t;
        private final String institucion;
        private final PDDocument doc;
        private final Oficial oficial;
        private PDImageXObject logoImagen;
        private final boolean horizontal;
        private final float anchoPagina;
        private final float altoPagina;
        private final float[] anchos;
        private final float tam;
        private int totalPaginas;
        private int pagina;
        /** La hoja que se abre empieza una especialidad nueva (no es la continuacion de la anterior). */
        private boolean seccionNueva;
        private PDPageContentStream cs;
        private float y;

        Dibujo(TablaReporte t, String institucion, PDDocument doc, Oficial oficial) {
            this.t = t;
            this.institucion = institucion;
            this.doc = doc;
            this.oficial = oficial;
            this.horizontal = t.columnas().size() > 8;
            PDRectangle a4 = PDRectangle.A4;
            this.anchoPagina = horizontal ? a4.getHeight() : a4.getWidth();
            this.altoPagina = horizontal ? a4.getWidth() : a4.getHeight();
            float suma = t.anchos().stream().mapToInt(Integer::intValue).sum();
            this.anchos = new float[t.columnas().size()];
            for (int i = 0; i < anchos.length; i++) {
                anchos[i] = (anchoPagina - 2 * MARGEN) * t.anchos().get(i) / suma;
            }
            this.tam = t.columnas().size() > 20 ? 6.5f : (t.columnas().size() > 12 ? 7f : 8f);
        }

        Dibujo total(int paginas) {
            this.totalPaginas = paginas;
            return this;
        }

        int dibujar() throws IOException {
            abrirPagina(true);
            encabezadoTabla();
            for (int i = 0; i < t.filas().size(); i++) {
                List<String> fila = t.filas().get(i);
                boolean seccion = t.esSeccion(i);
                float alto = seccion ? alturaSeccion() : alturaFila(fila, false);
                // una franja de seccion no se queda sola al pie de la hoja: se exige sitio tambien para la fila que sigue
                float necesario = seccion && i + 1 < t.filas().size() ? alto + alturaFila(t.filas().get(i + 1), false) : alto;
                boolean hojaNueva = seccion && t.seccionesAparte() && i > 0;
                if (hojaNueva || y - necesario < MARGEN + PIE) {
                    cerrarPagina();
                    seccionNueva = hojaNueva;
                    abrirPagina(false);
                    encabezadoTabla();
                }
                if (seccion) {
                    dibujarSeccion(TablaReporte.textoDeSeccion(fila), alto);
                } else {
                    dibujarFila(fila, alto);
                }
            }
            pie();
            firmas();
            cerrarPagina();
            return pagina;
        }

        private void abrirPagina(boolean primera) throws IOException {
            pagina++;
            if (doc != null) {
                PDPage p = new PDPage(new PDRectangle(anchoPagina, altoPagina));
                doc.addPage(p);
                cs = new PDPageContentStream(doc, p);
            }
            y = altoPagina - MARGEN;
            if (primera) {
                float arriba = y;
                boolean conLogo = tieneLogo();
                if (conLogo) {
                    dibujarLogo(arriba);
                }
                if (institucion != null && !institucion.isBlank()) {
                    centrado(institucion, NEGRITA, 11);
                }
                if (oficial != null) {
                    String numero = "N\u00B0 " + oficial.correlativo();
                    texto(numero, NEGRITA, 9, anchoPagina - MARGEN - ancho(NEGRITA, 9, limpio(numero)), arriba - 9, null);
                }
                centrado(t.titulo(), NEGRITA, 13);
                y -= 2;
                if (conLogo) {
                    y = Math.min(y, arriba - LOGO - 6);   // los filtros y la tabla empiezan debajo del logo
                }
                for (String linea : t.subtitulo()) {
                    texto(linea, NORMAL, 8, MARGEN, y - 8, null);
                    y -= 11;
                }
                y -= 6;
            } else {
                texto(t.titulo() + (seccionNueva ? "" : " (continuacion)"), NEGRITA, 8, MARGEN, y - 8, null);
                if (oficial != null) {
                    String numero = "N\u00B0 " + oficial.correlativo();
                    texto(numero, NEGRITA, 8, anchoPagina - MARGEN - ancho(NEGRITA, 8, limpio(numero)), y - 8, null);
                }
                y -= 12;
                linea(MARGEN, y, anchoPagina - MARGEN, 0.4f, 0.7f);
                y -= 6;
            }
        }

        private void cerrarPagina() throws IOException {
            if (cs == null) {
                return;
            }
            linea(MARGEN, MARGEN + 14, anchoPagina - MARGEN, 0.5f, 0f);
            texto("Fecha de emision: " + LocalDate.now().format(FECHA), NORMAL, 8, MARGEN, MARGEN + 3, null);
            String centro = oficial != null ? "Codigo de verificacion: " + oficial.codigoVerificacion() : "Reporte interno";
            texto(centro, oficial != null ? NORMAL : NORMAL, 8, (anchoPagina - ancho(NORMAL, 8, centro)) / 2, MARGEN + 3, null);
            String num = "Pagina " + pagina + " de " + totalPaginas;
            texto(num, NORMAL, 8, anchoPagina - MARGEN - ancho(NORMAL, 8, num), MARGEN + 3, null);
            cs.close();
            cs = null;
        }

        // ---- tabla --------------------------------------------------------------------------------

        private float alturaTexto(PDFont f, float tamano, String texto, float anchoCelda) {
            return renglones(f, tamano, texto, anchoCelda - 4).size() * tamano * 1.25f + 3;
        }

        private float alturaGrupos() {
            if (!t.tieneGrupos()) {
                return 0;
            }
            float max = 0;
            int col = 0;
            for (Grupo g : t.grupos()) {
                float ancho = 0;
                for (int k = 0; k < g.columnas(); k++) {
                    ancho += anchos[col + k];
                }
                if (!g.texto().isEmpty()) {
                    max = Math.max(max, alturaTexto(NEGRITA, tam, g.texto(), ancho));
                }
                col += g.columnas();
            }
            return max;
        }

        private float alturaColumnas() {
            float max = 0;
            for (int i = 0; i < anchos.length; i++) {
                max = Math.max(max, alturaTexto(NEGRITA, tam, t.columnas().get(i), anchos[i]));
            }
            return max;
        }

        private void encabezadoTabla() throws IOException {
            float hGrupos = alturaGrupos();
            float hCols = alturaColumnas();
            if (y - hGrupos - hCols < MARGEN + PIE) {
                return;
            }
            float x = MARGEN;
            if (t.tieneGrupos()) {
                int col = 0;
                for (Grupo g : t.grupos()) {
                    float ancho = 0;
                    for (int k = 0; k < g.columnas(); k++) {
                        ancho += anchos[col + k];
                    }
                    if (g.texto().isEmpty()) {
                        // columna sin grupo: su titulo ocupa las dos filas del encabezado
                        celda(x, y, ancho, hGrupos + hCols, t.columnas().get(col), NEGRITA, true, false, 0.88f, null);
                    } else {
                        celda(x, y, ancho, hGrupos, g.texto(), NEGRITA, true, false, 0.88f, null);
                        float xc = x;
                        for (int k = 0; k < g.columnas(); k++) {
                            celda(xc, y - hGrupos, anchos[col + k], hCols, t.columnas().get(col + k), NEGRITA, true, false, 0.94f, null);
                            xc += anchos[col + k];
                        }
                    }
                    x += ancho;
                    col += g.columnas();
                }
                y -= hGrupos + hCols;
            } else {
                for (int i = 0; i < anchos.length; i++) {
                    celda(x, y, anchos[i], hCols, t.columnas().get(i), NEGRITA, true, false, 0.88f, null);
                    x += anchos[i];
                }
                y -= hCols;
            }
        }

        private float alturaFila(List<String> fila, boolean enfatizada) {
            float max = tam * 1.25f + 3;
            for (int i = 0; i < anchos.length && i < fila.size(); i++) {
                if (!t.numericas().get(i)) {
                    max = Math.max(max, alturaTexto(esTotal(fila) ? NEGRITA : NORMAL, tam, fila.get(i), anchos[i]));
                }
            }
            return max;
        }

        private float alturaSeccion() {
            return tam * 1.25f + 7;
        }

        /** Franja de ancho completo con el titulo de la seccion (por ejemplo, la especialidad). */
        private void dibujarSeccion(String texto, float alto) throws IOException {
            celda(MARGEN, y, anchoPagina - 2 * MARGEN, alto, texto, NEGRITA, false, false, 0.80f, null);
            y -= alto;
        }

        private static boolean esTotal(List<String> fila) {
            return fila.contains("TOTAL") || fila.contains("PROMEDIO DEL CURSO");
        }

        private void dibujarFila(List<String> fila, float alto) throws IOException {
            boolean total = esTotal(fila);
            float x = MARGEN;
            for (int i = 0; i < anchos.length; i++) {
                String valor = i < fila.size() ? fila.get(i) : "";
                celda(x, y, anchos[i], alto, valor, total ? NEGRITA : NORMAL, false, t.numericas().get(i),
                        total ? 0.92f : 1f, SEMAFORO.get(valor));
                x += anchos[i];
            }
            y -= alto;
        }

        /** Un recuadro con texto (centrado en el encabezado, a la derecha si es numerico, a la izquierda si no). */
        private void celda(float x, float arriba, float ancho, float alto, String valor, PDFont fuente, boolean encabezado,
                           boolean numerica, float gris, float[] color) throws IOException {
            if (cs == null) {
                return;
            }
            if (gris < 1f) {
                cs.setNonStrokingColor(gris, gris, gris);
                cs.addRect(x, arriba - alto, ancho, alto);
                cs.fill();
            }
            cs.setStrokingColor(0.45f, 0.45f, 0.45f);
            cs.setLineWidth(0.4f);
            cs.addRect(x, arriba - alto, ancho, alto);
            cs.stroke();
            float yTexto = arriba - tam - 1.5f;
            for (String r : renglones(fuente, tam, valor, ancho - 4)) {
                float xt = x + 2;
                float w = ancho(fuente, tam, r);
                if (encabezado) {
                    xt = x + (ancho - w) / 2;
                } else if (numerica) {
                    xt = x + ancho - 2 - w;
                }
                texto(r, fuente, tam, xt, yTexto, color);
                yTexto -= tam * 1.25f;
            }
        }

        // ---- pie de la tabla y firmas ---------------------------------------------------------------

        private void pie() throws IOException {
            if (t.pie().isEmpty()) {
                return;
            }
            y -= 8;
            for (String nota : t.pie()) {
                for (String r : renglones(NORMAL, 7, nota, anchoPagina - 2 * MARGEN)) {
                    if (y - 9 < MARGEN + PIE) {
                        cerrarPagina();
                        abrirPagina(false);
                    }
                    texto(r, NORMAL, 7, MARGEN, y - 7, null);
                    y -= 9;
                }
            }
        }

        private void firmas() throws IOException {
            if (!t.firmas() && oficial == null) {
                return;
            }
            float necesario = oficial != null ? 100 : 58;
            if (y - necesario < MARGEN + PIE) {
                cerrarPagina();
                abrirPagina(false);
            }
            float yLinea = y - (oficial != null ? 62 : 40);
            float ancho = Math.min(180, (anchoPagina - 2 * MARGEN) / 3);
            float x1 = MARGEN + (anchoPagina - 2 * MARGEN) / 4 - ancho / 2;
            float x2 = MARGEN + 3 * (anchoPagina - 2 * MARGEN) / 4 - ancho / 2;
            linea(x1, yLinea, x1 + ancho, 0.8f, 0f);
            linea(x2, yLinea, x2 + ancho, 0.8f, 0f);
            String a = "Secretario Académico";
            String b = "Director General";
            texto(a, NORMAL, 8, x1 + (ancho - ancho(NORMAL, 8, a)) / 2, yLinea - 10, null);
            texto(b, NORMAL, 8, x2 + (ancho - ancho(NORMAL, 8, b)) / 2, yLinea - 10, null);
            y = yLinea - 14;
            if (oficial != null) {
                String sello = "(Firma y sello)";
                texto(sello, NORMAL, 7, x1 + (ancho - ancho(NORMAL, 7, sello)) / 2, yLinea - 19, null);
                texto(sello, NORMAL, 7, x2 + (ancho - ancho(NORMAL, 7, sello)) / 2, yLinea - 19, null);
                String validez = "Documento oficial: es valido con la firma y el sello de la institucion. Compruebe su autenticidad "
                        + "con el numero y el codigo de verificacion.";
                y = yLinea - 30;
                for (String r : renglones(NORMAL, 7, validez, anchoPagina - 2 * MARGEN)) {
                    texto(r, NORMAL, 7, (anchoPagina - ancho(NORMAL, 7, r)) / 2, y - 7, null);
                    y -= 9;
                }
            }
        }

        // ---- primitivas ---------------------------------------------------------------------------------

        private static final float LOGO = 46;

        private boolean tieneLogo() {
            return oficial != null && oficial.logo() != null && Files.isRegularFile(oficial.logo());
        }

        private void dibujarLogo(float arriba) throws IOException {
            if (cs == null) {
                return;
            }
            if (logoImagen == null) {
                logoImagen = PDImageXObject.createFromFile(oficial.logo().toString(), doc);
            }
            float escala = Math.min(LOGO / logoImagen.getWidth(), LOGO / logoImagen.getHeight());
            cs.drawImage(logoImagen, MARGEN, arriba - logoImagen.getHeight() * escala, logoImagen.getWidth() * escala,
                    logoImagen.getHeight() * escala);
        }

        private void centrado(String texto, PDFont fuente, float tamano) throws IOException {
            texto(texto, fuente, tamano, (anchoPagina - ancho(fuente, tamano, limpio(texto))) / 2, y - tamano, null);
            y -= tamano + 5;
        }

        private void texto(String texto, PDFont fuente, float tamano, float x, float yTexto, float[] color) throws IOException {
            if (cs == null) {
                return;
            }
            cs.beginText();
            cs.setFont(fuente, tamano);
            float[] c = color == null ? new float[] {0f, 0f, 0f} : color;
            cs.setNonStrokingColor(c[0], c[1], c[2]);
            cs.newLineAtOffset(x, yTexto);
            cs.showText(limpio(texto));
            cs.endText();
        }

        private void linea(float x1, float yLinea, float x2, float grosor, float gris) throws IOException {
            if (cs == null) {
                return;
            }
            cs.setStrokingColor(gris, gris, gris);
            cs.setLineWidth(grosor);
            cs.moveTo(x1, yLinea);
            cs.lineTo(x2, yLinea);
            cs.stroke();
        }
    }
}
