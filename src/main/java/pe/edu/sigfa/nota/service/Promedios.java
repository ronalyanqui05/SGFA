package pe.edu.sigfa.nota.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * El promedio ponderado semestral se corta a los dos primeros decimales, NO se redondea: 15.916 es 15.91 y no 15.92
 * (decision de la secretaria academica). La division se hace con {@link BigDecimal} para que un cociente exacto como
 * 14.42 no se quede en 14.41 por el error de la coma flotante.
 */
public final class Promedios {

    private Promedios() {
    }

    /** {@code sumaPonderada / totalCreditos} cortado (no redondeado) a 2 decimales. */
    public static double truncar2(double sumaPonderada, double totalCreditos) {
        return BigDecimal.valueOf(sumaPonderada).divide(BigDecimal.valueOf(totalCreditos), 2, RoundingMode.DOWN).doubleValue();
    }
}
