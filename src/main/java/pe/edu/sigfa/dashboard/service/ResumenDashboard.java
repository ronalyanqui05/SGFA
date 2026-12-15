package pe.edu.sigfa.dashboard.service;

/** @param periodoActualNombre null cuando ningun periodo esta en estado ACTIVO. */
public record ResumenDashboard(long totalEstudiantes, long estudiantesActivos, long totalProgramas,
                                long totalPlanes, String periodoActualNombre) {
}
