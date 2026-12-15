package pe.edu.sigfa.nota.service;

/**
 * Escala literal de logro sobre la nota 0-20 (Destacado/Logrado/En
 * proceso/Inicio/Previo al inicio), sembrada como {@code SituacionAcademica}
 * en V9__escala_literal_situaciones.sql. Registro de notas la usa para
 * autocompletar la Situacion apenas se tipea la nota -- el usuario puede
 * igual elegir otra (p.ej. Retirado, Convalidado) a mano despues.
 */
public final class EscalaLiteral {

    public static final String DESTACADO = "DESTACADO";
    public static final String LOGRADO = "LOGRADO";
    public static final String PROCESO = "PROCESO";
    public static final String INICIO = "INICIO";
    public static final String PREVIO_INICIO = "PREVIO_INICIO";

    private EscalaLiteral() {
    }

    /**
     * @param nota 0-20, o null (sin nota todavia).
     * @return el codigo de SituacionAcademica correspondiente: 19-20
     *         Destacado, 15-18 Logrado, 11-14 En proceso, 1-10 Inicio,
     *         0 o sin nota Previo al inicio.
     */
    public static String codigoPara(Double nota) {
        if (nota == null || nota == 0) {
            return PREVIO_INICIO;
        }
        if (nota >= 19) {
            return DESTACADO;
        }
        if (nota >= 15) {
            return LOGRADO;
        }
        if (nota >= 11) {
            return PROCESO;
        }
        return INICIO;
    }
}
