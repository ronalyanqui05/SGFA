package pe.edu.sigfa.importacion.service;

import java.util.List;

/**
 * Cada fila del Excel se procesa de forma independiente (una fila con
 * datos invalidos no aborta el resto): {@code exitosas + errores.size()}
 * siempre es igual a {@code totalFilas}.
 */
public record ResultadoImportacion(int totalFilas, int exitosas, List<ErrorImportacion> errores) {

    public boolean tieneErrores() {
        return !errores.isEmpty();
    }
}
