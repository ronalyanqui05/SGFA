package pe.edu.sigfa.nota.service;

/**
 * @param situacionId         null significa "fila no tocada por el usuario": se
 *                            ignora por completo, no crea ni modifica nada. Solo
 *                            los items con situacionId no nulo se procesan.
 * @param observacionEditable true cuando la observacion viene de la pantalla de notas, donde se escribe y se borra a mano:
 *                            un cambio solo de la observacion tambien se guarda, y una observacion vacia la borra. En las
 *                            cargas desde archivos (false) una observacion vacia no pisa la que ya tenia la nota.
 */
public record ItemNota(Long planCursoId, Double notaFinal, Long situacionId, String observacion, boolean observacionEditable) {

    public ItemNota(Long planCursoId, Double notaFinal, Long situacionId, String observacion) {
        this(planCursoId, notaFinal, situacionId, observacion, false);
    }
}
