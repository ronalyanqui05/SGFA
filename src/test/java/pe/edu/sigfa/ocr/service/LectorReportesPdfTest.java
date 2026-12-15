package pe.edu.sigfa.ocr.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.Test;

import pe.edu.sigfa.ocr.service.LectorReportesPdf.HojaLeida;

/** Arma un PDF de verdad (PDFBox) con hojas de reporte y lo lee con Tesseract: prueba de punta a punta del lote. */
class LectorReportesPdfTest {

    private static final float ALTO = PDRectangle.A4.getHeight();

    @Test
    void leeUnaHojaPorEstudianteYEnderezaLasGiradas() throws Exception {
        File pdf = File.createTempFile("lote-", ".pdf");
        pdf.deleteOnExit();
        try (PDDocument doc = new PDDocument()) {
            hojaDeReporte(doc, "76916587", "APAZA CONDORCALLO, Eynar", 0);
            hojaDeReporte(doc, "70123456", "QUISPE MAMANI, Rosa", 90);   // escaneada de costado
            doc.addPage(new PDPage(PDRectangle.A4));                      // hoja en blanco (p.ej. una caratula)
            doc.save(pdf);
        }
        List<int[]> avance = new ArrayList<>();
        LectorReportesPdf lector = new LectorReportesPdf(new OcrService(Files.createTempDirectory("tess-").toString()));

        List<HojaLeida> hojas = lector.leer(pdf, new LectorReportesPdf.Progreso() {
            @Override
            public void hoja(int actual, int total) {
                avance.add(new int[] {actual, total});
            }

            @Override
            public boolean cancelado() {
                return false;
            }
        });

        assertThat(hojas).hasSize(3);
        assertThat(avance).extracting(a -> a[0] + "/" + a[1]).containsExactly("1/3", "2/3", "3/3");

        var primera = hojas.get(0).reporte();
        assertThat(hojas.get(0).giroGrados()).isZero();
        assertThat(primera.matricula()).isEqualTo("76916587");
        assertThat(primera.apellidoPaterno()).isEqualTo("APAZA");
        assertThat(primera.apellidoMaterno()).isEqualTo("CONDORCALLO");
        assertThat(primera.periodo()).isEqualTo("2026-I");
        assertThat(primera.ciclo()).isEqualTo(1);
        assertThat(primera.cursos()).hasSize(3);
        assertThat(primera.cursos()).extracting(c -> c.nota()).containsExactly(16.0, 14.0, 16.0);
        assertThat(primera.cursos().get(1).situacion()).isEqualTo("PROCESO");

        var segunda = hojas.get(1);
        assertThat(segunda.giroGrados()).isNotZero();
        assertThat(segunda.reporte().matricula()).isEqualTo("70123456");
        assertThat(segunda.reporte().cursos()).hasSize(3);
        assertThat(segunda.imagen().getWidth()).isLessThanOrEqualTo(1600);

        var enBlanco = hojas.get(2).reporte();
        assertThat(enBlanco.matricula()).isNull();
        assertThat(enBlanco.cursos()).isEmpty();
        assertThat(enBlanco.advertencias()).isNotEmpty();
    }

    @Test
    void sePuedeCancelarEntreHojas() throws Exception {
        File pdf = File.createTempFile("lote-", ".pdf");
        pdf.deleteOnExit();
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage(PDRectangle.A4));
            doc.addPage(new PDPage(PDRectangle.A4));
            doc.save(pdf);
        }
        LectorReportesPdf lector = new LectorReportesPdf(new OcrService(Files.createTempDirectory("tess-").toString()));

        List<HojaLeida> hojas = lector.leer(pdf, new LectorReportesPdf.Progreso() {
            @Override
            public void hoja(int actual, int total) {
            }

            @Override
            public boolean cancelado() {
                return true;
            }
        });

        assertThat(hojas).isEmpty();
    }

    // ------------------------------------------------------------------- hoja de ejemplo

    private static void hojaDeReporte(PDDocument doc, String matricula, String nombre, int rotacion) throws IOException {
        PDPage pagina = new PDPage(PDRectangle.A4);
        pagina.setRotation(rotacion);
        doc.addPage(pagina);
        try (PDPageContentStream c = new PDPageContentStream(doc, pagina)) {
            texto(c, 12, 60, 60, "REPORTE DE CALIFICACIONES DE CURSOS Y MODULOS");
            texto(c, 10, 40, 110, "Apellidos y Nombres del Estudiante:");
            texto(c, 11, 270, 110, nombre);
            texto(c, 10, 40, 135, "Periodo Academico:");
            texto(c, 11, 270, 135, "2026 - I");
            texto(c, 10, 40, 155, "Ciclo - Seccion:");
            texto(c, 11, 270, 155, "CICLO I");
            texto(c, 10, 40, 180, "Nro. de Matricula:");
            texto(c, 11, 270, 180, matricula);

            texto(c, 9, 40, 235, "N");
            texto(c, 9, 150, 235, "CURSOS");
            texto(c, 9, 300, 235, "COMPETENCIA");
            texto(c, 9, 400, 235, "DEL CURSO");
            texto(c, 9, 480, 235, "SISTEMA");

            fila(c, 280, "1", "LECTURA Y ESCRITURA EN LA EDUCACION SUPERIOR", "LOGRADO", "16");
            fila(c, 320, "2", "RESOLUCION DE PROBLEMAS MATEMATICOS I", "EN PROCESO", "14");
            fila(c, 360, "3", "DESARROLLO PERSONAL I", "LOGRADO", "16");
            texto(c, 9, 60, 420, "PROMEDIO PONDERADO DEL PERIODO ACADEMICO");
        }
    }

    private static void fila(PDPageContentStream c, float y, String nro, String curso, String situacion, String nota)
            throws IOException {
        texto(c, 9, 45, y, nro);
        texto(c, 9, 70, y, curso);
        texto(c, 8, 300, y, "Competencia 3");
        texto(c, 9, 405, y, situacion);
        texto(c, 10, 500, y, nota);
    }

    /** {@code yDesdeArriba} se mide desde el borde superior de la hoja, como se lee. */
    private static void texto(PDPageContentStream c, float tam, float x, float yDesdeArriba, String texto)
            throws IOException {
        c.beginText();
        c.setFont(PDType1Font.HELVETICA, tam);
        c.newLineAtOffset(x, ALTO - yDesdeArriba);
        c.showText(texto);
        c.endText();
    }
}
