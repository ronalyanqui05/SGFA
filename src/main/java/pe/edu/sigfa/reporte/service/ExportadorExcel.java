package pe.edu.sigfa.reporte.service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.reporte.service.TablaReporte.Grupo;

/**
 * Escribe un {@link TablaReporte} en un .xlsx: titulo, filtros, encabezado agrupado (celdas combinadas), filas con los
 * numeros como numeros (para poder ordenar y sumar en Excel) y las notas al pie. Sale lista para imprimir en horizontal.
 */
@Component
public class ExportadorExcel {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public void escribir(TablaReporte tabla, String institucion, Path destino) {
        try (Workbook libro = new XSSFWorkbook(); OutputStream salida = Files.newOutputStream(destino)) {
            if (tabla.seccionesAparte() && !tabla.secciones().isEmpty()) {
                java.util.Set<String> usados = new java.util.HashSet<>();
                for (TablaReporte parte : tabla.partesPorSeccion()) {
                    escribirHoja(libro, libro.createSheet(nombreHojaDeSeccion(TablaReporte.textoDeSeccion(parte.filas().get(0)), usados)),
                            parte, institucion);
                }
            } else {
                escribirHoja(libro, libro.createSheet(nombreHoja(tabla.titulo())), tabla, institucion);
            }
            libro.write(salida);
        } catch (IOException e) {
            throw new SigfaException("No se pudo escribir el archivo Excel.", e);
        }
    }

    /**
     * Las fichas del grupo en Excel: una pestana por especialidad y, dentro, la ficha de cada estudiante con todos los
     * ciclos y cursos de su plan. Solo curso, nota y observaciones (PENDIENTE o SUBSANADO). Cada ficha empieza en hoja nueva
     * al imprimir.
     */
    public void escribirFichas(List<FichaGrupo> fichas, List<String> encabezado, String institucion, Path destino) {
        escribirFichas(fichas, encabezado, institucion, destino, null);
    }

    /** Igual, con una primera pestana "RESUMEN" con la tabla del reporte (conteos y situacion de cada estudiante). */
    public void escribirFichas(List<FichaGrupo> fichas, List<String> encabezado, String institucion, Path destino,
                               TablaReporte resumen) {
        escribirFichas(fichas, encabezado, institucion, destino, resumen, null);
    }

    /** Igual, y despues del RESUMEN una pestana "CHECK LIST" con SI/NO de pendientes por estudiante. */
    public void escribirFichas(List<FichaGrupo> fichas, List<String> encabezado, String institucion, Path destino,
                               TablaReporte resumen, TablaReporte checklist) {
        if (fichas.isEmpty()) {
            throw new SigfaException("No hay estudiantes para generar las fichas.");
        }
        try (Workbook libro = new XSSFWorkbook(); OutputStream salida = Files.newOutputStream(destino)) {
            CellStyle negrita = estilo(libro, true, false, null, HorizontalAlignment.LEFT);
            CellStyle franja = estilo(libro, true, true, IndexedColors.LIGHT_CORNFLOWER_BLUE, HorizontalAlignment.LEFT);
            CellStyle cicloEstilo = estilo(libro, true, true, IndexedColors.GREY_25_PERCENT, HorizontalAlignment.LEFT);
            CellStyle columnas = estilo(libro, true, true, IndexedColors.GREY_25_PERCENT, HorizontalAlignment.CENTER);
            CellStyle texto = estilo(libro, false, true, null, HorizontalAlignment.LEFT);
            CellStyle nota = estilo(libro, false, true, null, HorizontalAlignment.CENTER);
            java.util.Set<String> usados = new java.util.HashSet<>();
            if (resumen != null) {
                usados.add("resumen");
                escribirHoja(libro, libro.createSheet("RESUMEN"), resumen, institucion);
            }
            if (checklist != null) {
                usados.add("check list");
                escribirHoja(libro, libro.createSheet("CHECK LIST"), checklist, institucion);
            }
            for (FichaGrupo grupo : fichas) {
                Sheet hoja = libro.createSheet(nombreHojaDeSeccion(grupo.especialidad(), usados));
                int fila = 0;
                if (institucion != null && !institucion.isBlank()) {
                    celda(hoja.createRow(fila++), 0, institucion, negrita);
                }
                celda(hoja.createRow(fila++), 0, "FICHAS ACADEMICAS - " + grupo.especialidad().toUpperCase(java.util.Locale.ROOT), negrita);
                for (String linea : encabezado) {
                    celda(hoja.createRow(fila++), 0, linea, null);
                }
                fila++;
                for (FichaGrupo.Estudiante estudiante : grupo.estudiantes()) {
                    fila = fusionada(hoja, fila, estudiante.nombre() + "   |   DNI: " + estudiante.dni()
                            + (estudiante.codigo().isBlank() || estudiante.codigo().equals(estudiante.dni()) ? "" : "   |   Codigo: " + estudiante.codigo()), franja);
                    fila = fusionada(hoja, fila, "Programa de estudios: " + grupo.especialidad() + "   |   Plan de estudios: " + grupo.plan(), texto);
                    for (FichaGrupo.Ciclo ciclo : estudiante.ciclos()) {
                        fila = fusionada(hoja, fila, ciclo.titulo(), cicloEstilo);
                        Row cab = hoja.createRow(fila++);
                        celda(cab, 0, "Curso", columnas);
                        celda(cab, 1, "Nota", columnas);
                        celda(cab, 2, "Observaciones", columnas);
                        for (FichaGrupo.Curso curso : ciclo.cursos()) {
                            Row r = hoja.createRow(fila++);
                            celda(r, 0, curso.nombre(), texto);
                            if (curso.nota() == null) {
                                celda(r, 1, "-", nota);
                            } else {
                                Cell c = r.createCell(1);
                                c.setCellValue(curso.nota());
                                c.setCellStyle(nota);
                            }
                            celda(r, 2, curso.observacion(), texto);
                        }
                    }
                    hoja.setRowBreak(fila);   // cada ficha en su hoja al imprimir
                    fila += 2;
                }
                hoja.setColumnWidth(0, 62 * 256);
                hoja.setColumnWidth(1, 9 * 256);
                hoja.setColumnWidth(2, 70 * 256);
                hoja.getPrintSetup().setFitWidth((short) 1);
                hoja.getPrintSetup().setFitHeight((short) 0);
                hoja.setFitToPage(true);
            }
            libro.write(salida);
        } catch (IOException e) {
            throw new SigfaException("No se pudo escribir el archivo Excel.", e);
        }
    }

    /** Una fila de ancho completo (las 3 columnas combinadas); devuelve la fila siguiente. */
    private static int fusionada(Sheet hoja, int fila, String textoFila, CellStyle estilo) {
        Row r = hoja.createRow(fila);
        for (int c = 0; c < 3; c++) {
            celda(r, c, c == 0 ? textoFila : "", estilo);
        }
        hoja.addMergedRegion(new CellRangeAddress(fila, fila, 0, 2));
        return fila + 1;
    }

    /** Una pestana por especialidad: se conserva el final del nombre (lo que distingue una de otra) y no se repite. */
    private static String nombreHojaDeSeccion(String texto, java.util.Set<String> usados) {
        String base = texto.contains("  (") ? texto.substring(0, texto.indexOf("  (")) : texto;
        base = base.replaceAll("[\\\\/?*\\[\\]:]", " ").strip();
        String nombre = base;
        if (base.length() > 31) {
            nombre = base.substring(base.length() - 31);
            if (base.charAt(base.length() - 32) != ' ' && nombre.indexOf(' ') >= 0) {
                nombre = nombre.substring(nombre.indexOf(' ') + 1);   // sin la palabra cortada a la mitad
            }
            nombre = nombre.replaceFirst("^[-\\s]+", "").strip();
        }
        String candidato = nombre;
        for (int n = 2; !usados.add(candidato.toLowerCase(java.util.Locale.ROOT)); n++) {
            String sufijo = " (" + n + ")";
            candidato = nombre.substring(0, Math.min(nombre.length(), 31 - sufijo.length())) + sufijo;
        }
        return candidato;
    }

    private void escribirHoja(Workbook libro, Sheet hoja, TablaReporte tabla, String institucion) {
        {
            int columnas = tabla.columnas().size();
            CellStyle negrita = estilo(libro, true, false, null, HorizontalAlignment.LEFT);
            CellStyle encabezado = estilo(libro, true, true, IndexedColors.GREY_25_PERCENT, HorizontalAlignment.CENTER);
            CellStyle texto = estilo(libro, false, true, null, HorizontalAlignment.LEFT);
            CellStyle numero = estilo(libro, false, true, null, HorizontalAlignment.RIGHT);
            CellStyle resumenTexto = estilo(libro, true, true, IndexedColors.LIGHT_CORNFLOWER_BLUE, HorizontalAlignment.LEFT);
            CellStyle resumenNumero = estilo(libro, true, true, IndexedColors.LIGHT_CORNFLOWER_BLUE, HorizontalAlignment.RIGHT);

            int fila = 0;
            if (institucion != null && !institucion.isBlank()) {
                celda(hoja.createRow(fila++), 0, institucion, negrita);
            }
            celda(hoja.createRow(fila++), 0, tabla.titulo(), negrita);
            for (String linea : tabla.subtitulo()) {
                celda(hoja.createRow(fila++), 0, linea, null);
            }
            fila++;

            if (tabla.tieneGrupos()) {
                Row filaGrupos = hoja.createRow(fila);
                int col = 0;
                for (Grupo g : tabla.grupos()) {
                    for (int k = 0; k < g.columnas(); k++) {
                        celda(filaGrupos, col + k, k == 0 ? g.texto() : "", encabezado);
                    }
                    if (g.columnas() > 1) {
                        hoja.addMergedRegion(new CellRangeAddress(fila, fila, col, col + g.columnas() - 1));
                    }
                    col += g.columnas();
                }
                fila++;
            }
            Row filaColumnas = hoja.createRow(fila);
            for (int c = 0; c < columnas; c++) {
                celda(filaColumnas, c, tabla.columnas().get(c), encabezado);
            }
            hoja.createFreezePane(0, fila + 1);
            fila++;

            for (int indice = 0; indice < tabla.filas().size(); indice++) {
                List<String> datos = tabla.filas().get(indice);
                if (tabla.esSeccion(indice)) {
                    Row franja = hoja.createRow(fila);
                    for (int c = 0; c < columnas; c++) {
                        celda(franja, c, c == 0 ? TablaReporte.textoDeSeccion(datos) : "", resumenTexto);
                    }
                    if (columnas > 1) {
                        hoja.addMergedRegion(new CellRangeAddress(fila, fila, 0, columnas - 1));
                    }
                    fila++;
                    continue;
                }
                boolean resumen = datos.contains("TOTAL") || datos.contains("PROMEDIO DEL CURSO");
                Row r = hoja.createRow(fila++);
                for (int c = 0; c < columnas; c++) {
                    String valor = c < datos.size() ? datos.get(c) : "";
                    boolean numerica = tabla.numericas().get(c);
                    Double parseado = numerica ? comoNumero(valor) : null;
                    Cell cel = r.createCell(c);
                    if (parseado != null) {
                        cel.setCellValue(parseado);
                    } else {
                        cel.setCellValue(valor);
                    }
                    cel.setCellStyle(resumen ? (numerica ? resumenNumero : resumenTexto) : (numerica ? numero : texto));
                }
            }
            if (!tabla.pie().isEmpty()) {
                fila++;
                for (String nota : tabla.pie()) {
                    celda(hoja.createRow(fila++), 0, nota, null);
                }
            }
            fila++;
            celda(hoja.createRow(fila), 0, "Fecha de emision: " + LocalDate.now().format(FECHA), null);

            for (int c = 0; c < columnas; c++) {
                hoja.setColumnWidth(c, Math.min(255, Math.max(4, tabla.anchos().get(c) * 11 / 10 + 2)) * 256);
            }
            hoja.getPrintSetup().setLandscape(true);
            hoja.getPrintSetup().setFitWidth((short) 1);
            hoja.getPrintSetup().setFitHeight((short) 0);
            hoja.setFitToPage(true);
        }
    }

    /** "60", "15.00" -> numero; "85%", "-", "" o "4/4" se quedan como texto. */
    private static Double comoNumero(String valor) {
        if (valor == null || !valor.matches("-?\\d+([.,]\\d+)?")) {
            return null;
        }
        return Double.parseDouble(valor.replace(',', '.'));
    }

    private static String nombreHoja(String titulo) {
        String limpio = titulo.replaceAll("[\\\\/?*\\[\\]:]", " ").strip();
        return limpio.length() > 31 ? limpio.substring(0, 31) : limpio;
    }

    private static void celda(Row fila, int columna, String texto, CellStyle estilo) {
        Cell c = fila.createCell(columna);
        c.setCellValue(texto);
        if (estilo != null) {
            c.setCellStyle(estilo);
        }
    }

    private static CellStyle estilo(Workbook libro, boolean negrita, boolean borde, IndexedColors fondo, HorizontalAlignment alineacion) {
        CellStyle e = libro.createCellStyle();
        Font f = libro.createFont();
        f.setBold(negrita);
        e.setFont(f);
        e.setAlignment(alineacion);
        e.setVerticalAlignment(VerticalAlignment.CENTER);
        e.setWrapText(true);
        if (borde) {
            e.setBorderBottom(BorderStyle.THIN);
            e.setBorderTop(BorderStyle.THIN);
            e.setBorderLeft(BorderStyle.THIN);
            e.setBorderRight(BorderStyle.THIN);
        }
        if (fondo != null) {
            e.setFillForegroundColor(fondo.getIndex());
            e.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        return e;
    }
}
