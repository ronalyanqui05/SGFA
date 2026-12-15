package pe.edu.sigfa.reporte;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pe.edu.sigfa.reporte.service.ExportadorExcel;
import pe.edu.sigfa.reporte.service.ExportadorPdf;
import pe.edu.sigfa.reporte.service.TablaReporte;
import pe.edu.sigfa.reporte.service.TablaReporte.Grupo;

class ExportadoresTest {

    @TempDir
    Path carpeta;

    /** Tabla con encabezado agrupado (dos cursos x Sit./Nota/PTJ), acentos, un simbolo que la fuente no tiene y semaforo. */
    private static TablaReporte acta(int estudiantes) {
        List<List<String>> filas = new ArrayList<>();
        for (int i = 1; i <= estudiantes; i++) {
            filas.add(List.of(String.valueOf(i), "7000" + String.format("%04d", i), "PEÑA", "NÚÑEZ", "María Ω",
                    "L", "16", "48", "E", "14", "56", "ALTO"));
        }
        filas.add(List.of("", "", "PROMEDIO DEL CURSO", "", "", "", "15.00", "", "", "14.00", "", ""));
        return new TablaReporte("ACTA CONSOLIDADA DE NOTAS", List.of("Programa: Educación Secundaria", "Periodo: 2026-I"),
                List.of(new Grupo("", 1), new Grupo("", 1), new Grupo("", 1), new Grupo("", 1), new Grupo("", 1),
                        new Grupo("LECTURA Y ESCRITURA EN LA EDUCACIÓN SUPERIOR (3 cred.)", 3),
                        new Grupo("RESOLUCIÓN DE PROBLEMAS MATEMÁTICOS I (4 cred.)", 3), new Grupo("", 1)),
                List.of("N°", "N° Matricula", "Apellido paterno", "Apellido materno", "Nombres", "Sit.", "Nota", "PTJ", "Sit.",
                        "Nota", "PTJ", "Riesgo"),
                List.of(4, 10, 14, 14, 18, 4, 5, 6, 4, 5, 6, 8),
                List.of(true, false, false, false, false, false, true, true, false, true, true, false), filas,
                List.of("Sit.: D Destacado, L Logrado, E En proceso."), true);
    }

    @Test
    void excelTieneEncabezadoAgrupadoYNumerosComoNumeros() throws Exception {
        Path xlsx = carpeta.resolve("acta.xlsx");

        new ExportadorExcel().escribir(acta(3), "Escuela de Educación Superior Pedagógica Pública Juliaca", xlsx);

        try (var libro = new XSSFWorkbook(Files.newInputStream(xlsx))) {
            var hoja = libro.getSheetAt(0);
            assertThat(hoja.getSheetName()).isEqualTo("ACTA CONSOLIDADA DE NOTAS");
            assertThat(hoja.getRow(0).getCell(0).getStringCellValue()).startsWith("Escuela de Educación");
            assertThat(hoja.getRow(1).getCell(0).getStringCellValue()).isEqualTo("ACTA CONSOLIDADA DE NOTAS");
            // 2 grupos de 3 columnas combinadas
            assertThat(hoja.getNumMergedRegions()).isEqualTo(2);
            // filas 0-3 institucion, titulo y 2 filtros; la 4 en blanco; 5 = grupos; 6 = columnas; 7 en adelante = datos
            assertThat(hoja.getRow(5).getCell(5).getStringCellValue()).contains("LECTURA Y ESCRITURA");
            assertThat(hoja.getRow(6).getCell(1).getStringCellValue()).isEqualTo("N° Matricula");
            var primera = hoja.getRow(7);
            assertThat(primera.getCell(6).getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(primera.getCell(6).getNumericCellValue()).isEqualTo(16.0);
            assertThat(primera.getCell(2).getStringCellValue()).isEqualTo("PEÑA");
            assertThat(primera.getCell(1).getCellType()).isEqualTo(CellType.STRING);   // matricula: texto, no numero
        }
    }

    @Test
    void pdfConPocasFilasCabeEnUnaHojaConFirmasYAcentos() throws Exception {
        Path pdf = carpeta.resolve("acta.pdf");

        new ExportadorPdf().escribir(acta(3), "Escuela de Educación Superior Pedagógica Pública Juliaca", pdf);

        try (PDDocument doc = PDDocument.load(pdf.toFile())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            assertThat(doc.getPage(0).getMediaBox().getWidth()).isGreaterThan(doc.getPage(0).getMediaBox().getHeight());   // horizontal
            String texto = new PDFTextStripper().getText(doc);
            assertThat(texto).contains("ACTA CONSOLIDADA DE NOTAS", "Educación Superior", "PEÑA", "NÚÑEZ",
                    "Programa: Educación Secundaria", "Pagina 1 de 1", "Fecha de emision", "Secretario Académico", "Director General",
                    "PROMEDIO DEL CURSO", "Sit.: D Destacado");
            assertThat(texto).contains("María ?");   // el simbolo que la fuente no tiene se reemplaza, no rompe el PDF
        }
    }

    @Test
    void pdfLargoSeParteEnHojasYRepiteElEncabezado() throws Exception {
        Path pdf = carpeta.resolve("largo.pdf");

        new ExportadorPdf().escribir(acta(80), "Institución", pdf);

        try (PDDocument doc = PDDocument.load(pdf.toFile())) {
            int paginas = doc.getNumberOfPages();
            assertThat(paginas).isGreaterThanOrEqualTo(2);
            PDFTextStripper lector = new PDFTextStripper();
            lector.setStartPage(paginas);
            lector.setEndPage(paginas);
            String ultima = lector.getText(doc);
            assertThat(ultima).contains("Pagina " + paginas + " de " + paginas, "ACTA CONSOLIDADA DE NOTAS (continuacion)",
                    "N° Matricula", "Secretario Académico");
            lector.setStartPage(1);
            lector.setEndPage(1);
            assertThat(lector.getText(doc)).contains("Pagina 1 de " + paginas);
        }
    }

    @Test
    void unaTablaSinGruposNiFirmasSaleVerticalYSinLineasDeFirma() throws Exception {
        var tabla = new TablaReporte("COBERTURA DE NOTAS POR CICLO", List.of("Periodo: 2026-I"), null,
                List.of("Ciclo", "Cursos", "Estado"), List.of(14, 6, 9), List.of(false, true, false),
                List.of(List.of("PRIMER CICLO", "6", "Parcial"), List.of("SEGUNDO CICLO", "0", "Sin notas")), List.of(), false);
        Path pdf = carpeta.resolve("cobertura.pdf");

        new ExportadorPdf().escribir(tabla, "", pdf);

        try (PDDocument doc = PDDocument.load(pdf.toFile())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            assertThat(doc.getPage(0).getMediaBox().getHeight()).isGreaterThan(doc.getPage(0).getMediaBox().getWidth());   // vertical
            assertThat(new PDFTextStripper().getText(doc)).contains("PRIMER CICLO", "Parcial").doesNotContain("Secretario");
        }
    }

    /** Dos especialidades en una tabla con las secciones por separado: una pestana y una hoja de PDF cada una. */
    private static TablaReporte dosEspecialidades() {
        List<List<String>> filas = List.of(
                List.of("", "", "EDUCACION SECUNDARIA - ESPECIALIDAD COMUNICACION  (plan 143-2020)  -  1 estudiante, 0 con cursos pendientes", ""),
                List.of("1", "70000001", "ALVA PEREZ, Ana", "SIN DESAPROBADOS"),
                List.of("", "", "EDUCACION SECUNDARIA - ESPECIALIDAD MATEMATICA  (plan 076-2020)  -  1 estudiante, 1 con cursos pendientes", ""),
                List.of("1", "70000002", "BENITES RAMOS, Beto", "CON PENDIENTES"));
        return new TablaReporte("HISTORIAL DE CURSOS DESAPROBADOS", List.of("Periodo: 2024-II"), null,
                List.of("N°", "N° Matricula", "Apellidos y nombres", "Situacion"), List.of(3, 9, 26, 12),
                List.of(true, false, false, false), filas, List.of(), false, java.util.Set.of(0, 2), true);
    }

    @Test
    void conLasSeccionesAparteElExcelTieneUnaPestanaPorEspecialidad() throws Exception {
        Path xlsx = carpeta.resolve("historial.xlsx");

        new ExportadorExcel().escribir(dosEspecialidades(), "IESPP", xlsx);

        try (var libro = new XSSFWorkbook(Files.newInputStream(xlsx))) {
            assertThat(libro.getNumberOfSheets()).isEqualTo(2);
            assertThat(libro.getSheetName(0)).isEqualTo("ESPECIALIDAD COMUNICACION");
            assertThat(libro.getSheetName(1)).isEqualTo("ESPECIALIDAD MATEMATICA");
            var texto0 = new StringBuilder();
            libro.getSheetAt(0).forEach(f -> f.forEach(c -> texto0.append(c).append('|')));
            assertThat(texto0.toString()).contains("ALVA PEREZ, Ana").doesNotContain("BENITES");
        }
    }

    @Test
    void conLasSeccionesAparteElPdfEmpiezaCadaEspecialidadEnHojaNueva() throws Exception {
        Path pdf = carpeta.resolve("historial.pdf");

        new ExportadorPdf().escribir(dosEspecialidades(), "IESPP", pdf);

        try (PDDocument doc = PDDocument.load(pdf.toFile())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(2);
            var lector = new PDFTextStripper();
            lector.setStartPage(1);
            lector.setEndPage(1);
            assertThat(lector.getText(doc)).contains("COMUNICACION").doesNotContain("BENITES");
            lector.setStartPage(2);
            lector.setEndPage(2);
            assertThat(lector.getText(doc)).contains("MATEMATICA", "BENITES").doesNotContain("continuacion");
        }
    }
}
