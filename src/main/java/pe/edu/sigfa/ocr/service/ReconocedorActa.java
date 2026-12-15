package pe.edu.sigfa.ocr.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reconstruye, por posicion (no por texto corrido), las filas de
 * estudiante de un Acta Consolidada escaneada: agrupa las palabras de
 * {@link OcrService#reconocerPalabras} en bandas horizontales (una banda
 * = una fila de la tabla) y, dentro de cada banda, interpreta los tokens
 * de izquierda a derecha con una heuristica posicional.
 *
 * <p><b>Esto es un asistente de precarga, no un lector infalible</b>: el
 * resultado siempre se muestra en una grilla editable antes de guardar
 * nada (ver OcrActaController) -- un acta real tiene sesgo de escaneo,
 * letra desigual y columnas muy pegadas, asi que ninguna heuristica
 * posicional acierta el 100% de las celdas.</p>
 */
public final class ReconocedorActa {

    /** N° de matricula = DNI: 7 u 8 digitos (confirmado con el usuario). */
    private static final Pattern MATRICULA = Pattern.compile("^\\d{7,8}$");
    private static final Pattern NUMERO_CUALQUIERA = Pattern.compile("^\\d+$");
    private static final Pattern SOLO_LETRAS = Pattern.compile("^[\\p{L}]+$");

    private ReconocedorActa() {
    }

    /**
     * @param cantidadCursos cuantos cursos tiene el acta (columnas de notas),
     *                       para saber cuantos tokens restantes le tocan a
     *                       cada curso (se consumen de a 2 o 3: situacion,
     *                       nota, y opcionalmente puntaje -- el puntaje se
     *                       descarta, es nota x creditos, dato derivado).
     */
    public static List<FilaActaDetectada> agrupar(List<PalabraReconocida> palabras, int cantidadCursos) {
        List<List<PalabraReconocida>> filas = agruparEnFilas(palabras);
        List<FilaActaDetectada> resultado = new ArrayList<>();
        for (List<PalabraReconocida> fila : filas) {
            resultado.add(interpretarFila(fila, cantidadCursos));
        }
        return resultado;
    }

    /** Agrupa palabras en bandas horizontales usando su centro en Y, con tolerancia segun la altura tipica de palabra. */
    private static List<List<PalabraReconocida>> agruparEnFilas(List<PalabraReconocida> palabras) {
        List<PalabraReconocida> ordenadas = palabras.stream()
                .sorted(Comparator.comparingInt(PalabraReconocida::centroY))
                .toList();
        if (ordenadas.isEmpty()) {
            return List.of();
        }

        int alturaTipica = (int) ordenadas.stream().mapToInt(PalabraReconocida::alto).average().orElse(20);
        int tolerancia = Math.max(8, alturaTipica / 2);

        List<List<PalabraReconocida>> filas = new ArrayList<>();
        List<PalabraReconocida> filaActual = new ArrayList<>();
        int centroFilaActual = Integer.MIN_VALUE;

        for (PalabraReconocida palabra : ordenadas) {
            if (filaActual.isEmpty() || Math.abs(palabra.centroY() - centroFilaActual) <= tolerancia) {
                filaActual.add(palabra);
                centroFilaActual = promedioCentro(filaActual);
            } else {
                filas.add(ordenarPorX(filaActual));
                filaActual = new ArrayList<>(List.of(palabra));
                centroFilaActual = palabra.centroY();
            }
        }
        if (!filaActual.isEmpty()) {
            filas.add(ordenarPorX(filaActual));
        }
        return filas;
    }

    private static int promedioCentro(List<PalabraReconocida> fila) {
        return (int) fila.stream().mapToInt(PalabraReconocida::centroY).average().orElse(0);
    }

    private static List<PalabraReconocida> ordenarPorX(List<PalabraReconocida> fila) {
        return fila.stream().sorted(Comparator.comparingInt(PalabraReconocida::x)).toList();
    }

    private static FilaActaDetectada interpretarFila(List<PalabraReconocida> fila, int cantidadCursos) {
        List<String> tokens = fila.stream().map(PalabraReconocida::texto).toList();
        int i = 0;

        String ordenNro = null;
        if (i < tokens.size() && NUMERO_CUALQUIERA.matcher(tokens.get(i)).matches() && tokens.get(i).length() <= 3) {
            ordenNro = tokens.get(i);
            i++;
        }

        String matricula = null;
        if (i < tokens.size() && MATRICULA.matcher(tokens.get(i)).matches()) {
            matricula = tokens.get(i);
            i++;
        }

        List<String> nombreCompleto = new ArrayList<>();
        while (i < tokens.size() && SOLO_LETRAS.matcher(tokens.get(i)).matches() && tokens.get(i).length() > 1) {
            nombreCompleto.add(tokens.get(i));
            i++;
        }
        // Mejor esfuerzo: las 2 primeras palabras son apellido paterno y
        // materno, el resto son los nombres (patron del formato peruano de
        // actas de instituto pedagogico; se confirmo contra el acta real).
        String apellidoPaterno = nombreCompleto.size() > 0 ? nombreCompleto.get(0) : null;
        String apellidoMaterno = nombreCompleto.size() > 1 ? nombreCompleto.get(1) : null;
        String nombres = nombreCompleto.size() > 2
                ? String.join(" ", nombreCompleto.subList(2, nombreCompleto.size())) : null;

        List<FilaActaDetectada.NotaCurso> notas = new ArrayList<>();
        List<String> restantes = tokens.subList(Math.min(i, tokens.size()), tokens.size());
        int j = 0;
        for (int curso = 0; curso < cantidadCursos; curso++) {
            String situacion = j < restantes.size() ? restantes.get(j) : null;
            String nota = j + 1 < restantes.size() ? restantes.get(j + 1) : null;
            notas.add(new FilaActaDetectada.NotaCurso(situacion, nota));
            // Si el siguiente token tambien es numerico, es el "PTJ" (nota x
            // creditos) de este mismo curso -- se descarta, es derivado.
            int avance = 2;
            if (j + 2 < restantes.size() && NUMERO_CUALQUIERA.matcher(restantes.get(j + 2)).matches()
                    && nota != null && NUMERO_CUALQUIERA.matcher(nota).matches()) {
                avance = 3;
            }
            j += avance;
        }

        return new FilaActaDetectada(ordenNro, matricula, apellidoPaterno, apellidoMaterno, nombres, notas);
    }

    /** Una fila de estudiante detectada en el acta; cualquier campo puede ser null (no se reconocio). */
    public record FilaActaDetectada(String ordenNro, String matricula, String apellidoPaterno,
                                     String apellidoMaterno, String nombres, List<NotaCurso> notasPorCurso) {

        /** @param situacionTexto letra cruda del acta (L/D/E/T...), sin traducir todavia a SituacionAcademica. */
        public record NotaCurso(String situacionTexto, String notaTexto) {
        }
    }
}
