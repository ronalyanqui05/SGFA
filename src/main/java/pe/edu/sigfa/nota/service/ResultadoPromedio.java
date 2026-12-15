package pe.edu.sigfa.nota.service;

/** @param promedio null cuando ningun curso del ciclo cuenta todavia para el promedio. */
public record ResultadoPromedio(double sumaPonderada, int totalCreditos, Double promedio) {
}
