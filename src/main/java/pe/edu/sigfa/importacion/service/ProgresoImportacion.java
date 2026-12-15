package pe.edu.sigfa.importacion.service;

/**
 * Avisa el avance de una importacion larga. Lo llama el hilo que importa, no el hilo de la interfaz: quien lo
 * implemente debe ser seguro entre hilos (por ejemplo {@code Task.updateProgress}).
 */
@FunctionalInterface
public interface ProgresoImportacion {

    /** No informa nada: para los usos que no muestran barra (y las pruebas). */
    ProgresoImportacion NINGUNO = (fraccion, mensaje) -> { };

    /**
     * @param fraccion avance de 0.0 a 1.0.
     * @param mensaje  que se esta haciendo ahora, para mostrarlo junto a la barra.
     */
    void avance(double fraccion, String mensaje);
}
