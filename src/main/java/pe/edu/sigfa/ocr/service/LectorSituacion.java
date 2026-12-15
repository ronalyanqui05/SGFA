package pe.edu.sigfa.ocr.service;

import java.util.List;
import java.util.Map;

import pe.edu.sigfa.nota.service.EscalaLiteral;

/**
 * Traduce lo que el OCR leyo en una celda de "situacion" a un codigo de la
 * escala literal ({@link EscalaLiteral}): acepta la letra sola (D, L, E, I,
 * P) o la palabra (Destacado, Logrado, En proceso, Inicio, Previo al
 * inicio), con tolerancia a errores de lectura ("tosraDO" sigue siendo
 * Logrado).
 */
public final class LectorSituacion {

    private static final Map<String, String> POR_LETRA = Map.of(
            "D", EscalaLiteral.DESTACADO,
            "L", EscalaLiteral.LOGRADO,
            "E", EscalaLiteral.PROCESO,
            "I", EscalaLiteral.INICIO,
            "P", EscalaLiteral.PREVIO_INICIO);

    private static final List<Map.Entry<String, String>> POR_PALABRA = List.of(
            Map.entry("DESTACADO", EscalaLiteral.DESTACADO),
            Map.entry("LOGRADO", EscalaLiteral.LOGRADO),
            Map.entry("EN PROCESO", EscalaLiteral.PROCESO),
            Map.entry("PREVIO AL INICIO", EscalaLiteral.PREVIO_INICIO),
            Map.entry("INICIO", EscalaLiteral.INICIO));

    private static final double UMBRAL = 0.7;

    private LectorSituacion() {
    }

    /** @return el codigo de {@link EscalaLiteral}, o null si el texto no se parece a ninguna situacion. */
    public static String codigoDe(String texto) {
        String normalizado = EmparejadorNombres.normalizar(texto);
        if (normalizado.isEmpty()) {
            return null;
        }
        if (normalizado.length() == 1) {
            return POR_LETRA.get(normalizado);
        }
        // "En proceso" se parte en 2 lineas en la celda y a veces solo se lee "EN"; "PREVIO" tambien suele quedar solo.
        if (normalizado.equals("EN") || normalizado.startsWith("EN ")) {
            return EscalaLiteral.PROCESO;
        }
        if (normalizado.startsWith("PREVIO")) {
            return EscalaLiteral.PREVIO_INICIO;
        }
        String mejor = null;
        double mejorPuntaje = 0;
        for (Map.Entry<String, String> candidato : POR_PALABRA) {
            double puntaje = EmparejadorNombres.similitud(normalizado, candidato.getKey());
            if (puntaje > mejorPuntaje) {
                mejorPuntaje = puntaje;
                mejor = candidato.getValue();
            }
        }
        return mejorPuntaje >= UMBRAL ? mejor : null;
    }

    /** Prueba el texto completo de la celda y, si no se parece, cada palabra suelta (descarta el ruido de al lado). */
    public static String codigoDe(List<String> palabras) {
        String junto = codigoDe(String.join(" ", palabras));
        if (junto != null) {
            return junto;
        }
        for (String palabra : palabras) {
            String codigo = codigoDe(palabra);
            if (codigo != null) {
                return codigo;
            }
        }
        return null;
    }
}
