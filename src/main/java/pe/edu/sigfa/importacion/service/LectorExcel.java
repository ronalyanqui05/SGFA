package pe.edu.sigfa.importacion.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;

/**
 * Lectura tolerante de celdas .xlsx para los importadores (Fase 13): el
 * mismo dato puede llegar como texto, numero o fecha segun como haya
 * quedado guardada la celda en Excel (p.ej. un "codigo" que Excel guarda
 * como numero en vez de texto), asi que cada metodo normaliza al tipo
 * Java esperado en vez de asumir el tipo de celda declarado. Lanza
 * {@link IllegalArgumentException} con un mensaje en espanol ante un
 * valor no interpretable -- los servicios de importacion lo atrapan y lo
 * atribuyen a la fila que lo produjo.
 */
final class LectorExcel {

    private static final DataFormatter FORMATEADOR = new DataFormatter();

    private LectorExcel() {
    }

    static String texto(Row fila, int columna) {
        if (fila == null) {
            return null;
        }
        Cell celda = fila.getCell(columna);
        if (celda == null) {
            return null;
        }
        String valor = FORMATEADOR.formatCellValue(celda).trim();
        return valor.isEmpty() ? null : valor;
    }

    static Integer entero(Row fila, int columna) {
        String texto = texto(fila, columna);
        if (texto == null) {
            return null;
        }
        try {
            return (int) Double.parseDouble(texto.replace(",", "."));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("\"" + texto + "\" no es un numero valido.");
        }
    }

    static Double decimal(Row fila, int columna) {
        String texto = texto(fila, columna);
        if (texto == null) {
            return null;
        }
        try {
            return Double.parseDouble(texto.replace(",", "."));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("\"" + texto + "\" no es un numero valido.");
        }
    }

    static LocalDate fecha(Row fila, int columna) {
        if (fila == null) {
            return null;
        }
        Cell celda = fila.getCell(columna);
        if (celda == null) {
            return null;
        }
        if (celda.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(celda)) {
            return celda.getLocalDateTimeCellValue().toLocalDate();
        }
        String texto = texto(fila, columna);
        if (texto == null) {
            return null;
        }
        try {
            return LocalDate.parse(texto);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("\"" + texto + "\" no es una fecha valida (use AAAA-MM-DD).");
        }
    }

    static String textoObligatorio(Row fila, int columna, String nombreCampo) {
        String valor = texto(fila, columna);
        if (valor == null) {
            throw new IllegalArgumentException("Falta el dato \"" + nombreCampo + "\".");
        }
        return valor;
    }

    /** Fin de los datos: la fila ya no existe o todas sus celdas relevantes estan vacias. */
    static boolean filaVacia(Row fila, int columnas) {
        if (fila == null) {
            return true;
        }
        for (int i = 0; i < columnas; i++) {
            if (texto(fila, i) != null) {
                return false;
            }
        }
        return true;
    }

    static String normalizarMayusculas(String texto) {
        return texto == null ? null : texto.trim().toUpperCase(Locale.ROOT);
    }
}
