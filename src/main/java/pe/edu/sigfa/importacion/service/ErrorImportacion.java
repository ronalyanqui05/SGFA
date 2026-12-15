package pe.edu.sigfa.importacion.service;

/** @param fila numero de fila del Excel (1-indexado, contando la cabecera) donde ocurrio el error. */
public record ErrorImportacion(int fila, String mensaje) {
}
