package pe.edu.sigfa.reporte.service;

/**
 * Reglas academicas de la institucion que usan los reportes (confirmadas por la secretaria academica):
 * se aprueba un curso con nota 11 o mas (asi "En proceso", 11-14, cuenta como aprobado) y se promueve al siguiente
 * ciclo con el 75% o mas de los creditos del ciclo aprobados ("Si el estudiante aprobo mas del 75% de creditos, podra
 * ser promovido al siguiente semestre", impreso en el reporte de calificaciones). Es informacion interna: no aparece
 * en la ficha academica.
 */
public final class ReglasAcademicas {

    public static final double NOTA_MINIMA_APROBATORIA = 11;
    public static final double PORCENTAJE_PROMOCION = 0.75;

    private ReglasAcademicas() {
    }

    public static boolean aprobada(Double nota) {
        return nota != null && nota >= NOTA_MINIMA_APROBATORIA;
    }
}
