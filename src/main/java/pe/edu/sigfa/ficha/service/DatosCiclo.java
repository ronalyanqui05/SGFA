package pe.edu.sigfa.ficha.service;

import java.util.List;

import pe.edu.sigfa.nota.service.ResultadoPromedio;

public record DatosCiclo(int numero, String nombre, List<FilaFichaCiclo> filas, ResultadoPromedio promedio) {
}
