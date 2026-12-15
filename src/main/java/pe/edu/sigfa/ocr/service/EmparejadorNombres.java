package pe.edu.sigfa.ocr.service;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * Compara nombres de forma tolerante a los errores tipicos del OCR (tildes
 * perdidas, una letra mal leida, espacios de mas): sirve para emparejar el
 * nombre de un curso o de un programa escaneado con el del catalogo.
 */
public final class EmparejadorNombres {

    /** Similitud minima (0-1) para aceptar una coincidencia. */
    public static final double UMBRAL = 0.78;
    /** Ventaja minima sobre el segundo mejor candidato para no considerarlo ambiguo. */
    private static final double MARGEN = 0.03;

    private EmparejadorNombres() {
    }

    public static String normalizar(String texto) {
        if (texto == null) {
            return "";
        }
        String sinTildes = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinTildes.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9 ]", " ").replaceAll("\\s+", " ").strip();
    }

    /** Similitud 0-1 entre dos textos (1 = iguales tras normalizar); la contencion total cuenta como casi igual. */
    public static double similitud(String a, String b) {
        String x = normalizar(a);
        String y = normalizar(b);
        if (x.isEmpty() || y.isEmpty()) {
            return 0;
        }
        if (x.equals(y)) {
            return 1;
        }
        // Una diferencia de pocas letras ("... I" frente a "... II") NO es contencion: son cursos distintos.
        if (Math.min(x.length(), y.length()) >= 8 && Math.abs(x.length() - y.length()) >= 4
                && (x.contains(y) || y.contains(x))) {
            return 0.95;
        }
        int distancia = distanciaLevenshtein(x, y);
        double porLetras = 1.0 - (double) distancia / Math.max(x.length(), y.length());
        // El OCR a veces desordena las palabras de un nombre en 2 lineas: tambien se compara palabra a palabra.
        return Math.max(porLetras, 0.97 * similitudPorPalabras(x, y));
    }

    /**
     * Cuanto de cada texto encuentra pareja (con tolerancia a errores) en el otro, sin importar el orden de las
     * palabras; cada palabra pesa segun su largo, asi un "EL" mal leido casi no cuenta.
     */
    private static double similitudPorPalabras(String x, String y) {
        String[] a = x.split(" ");
        String[] b = y.split(" ");
        double total = java.util.Arrays.stream(a).mapToInt(String::length).sum()
                + java.util.Arrays.stream(b).mapToInt(String::length).sum();
        return (mejoresParejas(a, b) + mejoresParejas(b, a)) / total;
    }

    private static double mejoresParejas(String[] de, String[] en) {
        double suma = 0;
        for (String palabra : de) {
            double mejor = 0;
            for (String otra : en) {
                int d = distanciaLevenshtein(palabra, otra);
                mejor = Math.max(mejor, 1.0 - (double) d / Math.max(palabra.length(), otra.length()));
            }
            suma += mejor >= 0.7 ? mejor * palabra.length() : 0;
        }
        return suma;
    }

    /** El candidato mas parecido a {@code texto}, solo si supera el umbral y no hay otro casi igual de bueno. */
    public static <T> Optional<T> mejorCoincidencia(String texto, List<T> candidatos, Function<T, String> nombreDe) {
        T mejor = null;
        double puntajeMejor = 0;
        double puntajeSegundo = 0;
        for (T candidato : candidatos) {
            double puntaje = similitud(texto, nombreDe.apply(candidato));
            if (puntaje > puntajeMejor) {
                puntajeSegundo = puntajeMejor;
                puntajeMejor = puntaje;
                mejor = candidato;
            } else if (puntaje > puntajeSegundo) {
                puntajeSegundo = puntaje;
            }
        }
        boolean exacto = puntajeMejor >= 1.0;
        if (mejor == null || puntajeMejor < UMBRAL || (!exacto && puntajeMejor - puntajeSegundo < MARGEN)) {
            return Optional.empty();
        }
        return Optional.of(mejor);
    }

    /**
     * Que fraccion de las palabras (de 4+ letras) de {@code nombre} aparece,
     * con tolerancia, en {@code texto}. Sirve para ubicar un programa de
     * estudios dentro del texto completo del encabezado de un reporte.
     */
    public static double cobertura(String nombre, String texto) {
        List<String> palabrasNombre = java.util.Arrays.stream(normalizar(nombre).split(" "))
                .filter(p -> p.length() >= 4).toList();
        if (palabrasNombre.isEmpty()) {
            return 0;
        }
        String[] palabrasTexto = normalizar(texto).split(" ");
        long encontradas = palabrasNombre.stream()
                .filter(p -> java.util.Arrays.stream(palabrasTexto).anyMatch(t -> similitud(p, t) >= 0.8))
                .count();
        return (double) encontradas / palabrasNombre.size();
    }

    private static int distanciaLevenshtein(String a, String b) {
        int[] anterior = new int[b.length() + 1];
        int[] actual = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            anterior[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            actual[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int costo = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                actual[j] = Math.min(Math.min(actual[j - 1] + 1, anterior[j] + 1), anterior[j - 1] + costo);
            }
            int[] aux = anterior;
            anterior = actual;
            actual = aux;
        }
        return anterior[b.length()];
    }
}
