package pe.edu.sigfa.ocr.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Busca, de forma tolerante, los datos de un estudiante dentro del texto
 * crudo que devolvio el OCR de un documento escaneado (DNI, ficha...).
 * Nunca lanza excepcion ni exige que un campo este presente: si no
 * encuentra algo, simplemente no lo completa y el usuario lo llena a mano
 * en el formulario -- el OCR es un asistente de llenado, no un
 * importador automatico (ver ADR 0001 / plan de OCR).
 */
public final class ExtractorDatosEstudiante {

    private static final Pattern DNI = Pattern.compile("\\b(\\d{8})\\b");
    private static final Pattern NOMBRES = Pattern.compile(
            "(?im)^\\s*NOMBRES?\\s*[:\\-]?\\s*(.+)$");
    private static final Pattern APELLIDO_PATERNO = Pattern.compile(
            "(?im)^\\s*APELLIDO\\s*PATERNO\\s*[:\\-]?\\s*(.+)$");
    private static final Pattern APELLIDO_MATERNO = Pattern.compile(
            "(?im)^\\s*APELLIDO\\s*MATERNO\\s*[:\\-]?\\s*(.+)$");
    private static final Pattern APELLIDOS_JUNTOS = Pattern.compile(
            "(?im)^\\s*APELLIDOS\\s*[:\\-]?\\s*(.+)$");
    private static final Pattern FECHA_NACIMIENTO = Pattern.compile(
            "(?im)FECHA\\s*(DE\\s*)?NACIMIENTO\\s*[:\\-]?\\s*(\\d{1,2}[/\\-]\\d{1,2}[/\\-]\\d{2,4})");
    private static final DateTimeFormatter[] FORMATOS_FECHA = {
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("d/M/yyyy"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("d-M-yyyy"),
    };

    private ExtractorDatosEstudiante() {
    }

    public static DatosDetectados extraer(String textoOcr) {
        if (textoOcr == null || textoOcr.isBlank()) {
            return new DatosDetectados(null, null, null, null, null);
        }
        String dni = buscar(DNI, textoOcr);
        String nombres = buscar(NOMBRES, textoOcr);
        String apellidoPaterno = buscar(APELLIDO_PATERNO, textoOcr);
        String apellidoMaterno = buscar(APELLIDO_MATERNO, textoOcr);
        if (apellidoPaterno == null) {
            // Algunos documentos traen "Apellidos: PEREZ GOMEZ" en una sola
            // linea en vez de paterno/materno por separado: se toma la
            // primera palabra como paterno y el resto como materno, mejor
            // esfuerzo -- el usuario corrige si quedo mal partido.
            String apellidosJuntos = buscar(APELLIDOS_JUNTOS, textoOcr);
            if (apellidosJuntos != null) {
                String[] partes = apellidosJuntos.trim().split("\\s+", 2);
                apellidoPaterno = partes[0];
                apellidoMaterno = partes.length > 1 ? partes[1] : null;
            }
        }
        LocalDate fechaNacimiento = buscarFecha(textoOcr);
        return new DatosDetectados(dni, nombres, apellidoPaterno, apellidoMaterno, fechaNacimiento);
    }

    private static String buscar(Pattern patron, String texto) {
        Matcher m = patron.matcher(texto);
        if (!m.find()) {
            return null;
        }
        String valor = m.group(m.groupCount()).strip();
        return valor.isEmpty() ? null : valor;
    }

    private static LocalDate buscarFecha(String texto) {
        Matcher m = FECHA_NACIMIENTO.matcher(texto);
        if (!m.find()) {
            return null;
        }
        String valor = m.group(2);
        for (DateTimeFormatter formato : FORMATOS_FECHA) {
            try {
                return LocalDate.parse(valor, formato);
            } catch (DateTimeParseException ignorada) {
                // se prueba el siguiente formato
            }
        }
        return null;
    }

    /** Campos que se lograron reconocer; cualquiera puede ser null. */
    public record DatosDetectados(String dni, String nombres, String apellidoPaterno, String apellidoMaterno,
                                   LocalDate fechaNacimiento) {
    }
}
