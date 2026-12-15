package pe.edu.sigfa.periodo.service;

import java.util.Locale;

import pe.edu.sigfa.periodo.domain.PeriodoAcademico;

/**
 * Orden cronologico de los periodos: por anio y, dentro del anio, I, II y despues los demas (los extraordinarios van
 * despues del II). Lo usan los reportes y la ficha para saber cual nota de un curso es la mas reciente.
 */
public final class OrdenPeriodo {

    private OrdenPeriodo() {
    }

    public static int de(PeriodoAcademico p) {
        String nombre = p.getNombre().toUpperCase(Locale.ROOT);
        int semestre = nombre.endsWith("-II") ? 2 : nombre.endsWith("-I") ? 1 : 3;
        return p.getAnio() * 10 + semestre;
    }
}
