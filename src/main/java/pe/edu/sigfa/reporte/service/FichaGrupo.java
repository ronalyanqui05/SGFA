package pe.edu.sigfa.reporte.service;

import java.util.List;

/**
 * Las fichas de los estudiantes de una especialidad, listas para el Excel de fichas del grupo: por estudiante, todos los
 * ciclos del plan con todos sus cursos y la nota vigente de cada uno (sin creditos, puntaje ni fecha).
 *
 * @param especialidad nombre del programa de estudios.
 * @param plan         plan de estudios (codigo y nombre).
 */
public record FichaGrupo(String especialidad, String plan, List<Estudiante> estudiantes) {

    /**
     * @param cicloInicio  el primer ciclo en que el estudiante tiene notas; los cursos de ciclos anteriores sin nota son de traslado.
     * @param tipoTraslado "INTERNO" (cursó antes en otra especialidad de este instituto), "EXTERNO" (viene de otro pedagogico) o ""
     *                     si tiene notas desde el primer ciclo.
     */
    public record Estudiante(String nombre, String dni, String codigo, int cicloInicio, String tipoTraslado, List<Ciclo> ciclos) {
    }

    public record Ciclo(int numero, String titulo, List<Curso> cursos) {
    }

    /**
     * @param nota        la nota vigente (la mas reciente hasta el periodo elegido), o null si no tiene nota en el curso.
     * @param observacion PENDIENTE, SUBSANADO con el detalle, o vacia.
     * @param periodo     el periodo de la nota vigente ("" si no tiene nota).
     * @param subsanado   true si el curso se desaprobo antes y la nota vigente esta aprobada (o dice SUBSANADO en su observacion).
     * @param traslado    true si no tiene nota y es de un ciclo anterior al primero con notas: el estudiante se traslado y no es pendiente.
     */
    public record Curso(String nombre, Double nota, String observacion, String periodo, boolean subsanado, boolean traslado) {
    }
}
