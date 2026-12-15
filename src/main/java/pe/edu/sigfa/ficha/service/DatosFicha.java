package pe.edu.sigfa.ficha.service;

import java.util.List;

/** Ensamblado completo de datos para una ficha, independiente de JasperReports (testeable sin el motor de reportes). */
public record DatosFicha(String institucionNombre, String institucionSiglas, String institucionDireccion,
                          String logoPath, String estudianteNombreCompleto, String estudianteDni,
                          String estudianteCodigo, String programaNombre, String planCodigo, String planNombre,
                          List<DatosCiclo> ciclos) {
}
