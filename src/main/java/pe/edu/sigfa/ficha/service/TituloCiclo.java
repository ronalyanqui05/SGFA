package pe.edu.sigfa.ficha.service;

/** Titulo con que la ficha academica rotula cada ciclo: el ordinal en letras ("PRIMER CICLO"). */
public final class TituloCiclo {

    private static final String[] ORDINALES = {"PRIMER", "SEGUNDO", "TERCER", "CUARTO", "QUINTO", "SEXTO",
            "SÉPTIMO", "OCTAVO", "NOVENO", "DÉCIMO"};

    private TituloCiclo() {
    }

    /** @return p.ej. "TERCER CICLO"; fuera de 1-10 (no hay planes asi) cae a "CICLO 11". */
    public static String de(int numero) {
        if (numero < 1 || numero > ORDINALES.length) {
            return "CICLO " + numero;
        }
        return ORDINALES[numero - 1] + " CICLO";
    }
}
