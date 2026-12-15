package pe.edu.sigfa.dashboard.service;

import java.util.List;

import org.springframework.stereotype.Service;

import pe.edu.sigfa.estudiante.domain.EstadoEstudiante;
import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.periodo.domain.EstadoPeriodoAcademico;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.repository.PeriodoAcademicoRepository;
import pe.edu.sigfa.programa.repository.PlanEstudioRepository;
import pe.edu.sigfa.programa.repository.ProgramaEstudioRepository;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Solo agrega conteos de solo-lectura para la pantalla principal; no hay
 * reglas de negocio propias. "Fichas generadas" queda fuera a proposito:
 * esa funcionalidad todavia no existe (llega en la Fase 12).
 */
@Service
public class DashboardService {

    private final EstudianteRepository estudianteRepository;
    private final ProgramaEstudioRepository programaEstudioRepository;
    private final PlanEstudioRepository planEstudioRepository;
    private final PeriodoAcademicoRepository periodoAcademicoRepository;
    private final SesionActual sesionActual;

    public DashboardService(EstudianteRepository estudianteRepository,
                             ProgramaEstudioRepository programaEstudioRepository,
                             PlanEstudioRepository planEstudioRepository,
                             PeriodoAcademicoRepository periodoAcademicoRepository, SesionActual sesionActual) {
        this.estudianteRepository = estudianteRepository;
        this.programaEstudioRepository = programaEstudioRepository;
        this.planEstudioRepository = planEstudioRepository;
        this.periodoAcademicoRepository = periodoAcademicoRepository;
        this.sesionActual = sesionActual;
    }

    public ResumenDashboard obtenerResumen() {
        sesionActual.requerirAutenticacion();

        long totalEstudiantes = estudianteRepository.count();
        long estudiantesActivos = estudianteRepository.countByEstado(EstadoEstudiante.ACTIVO);
        long totalProgramas = programaEstudioRepository.count();
        long totalPlanes = planEstudioRepository.count();

        List<PeriodoAcademico> activos = periodoAcademicoRepository
                .findByEstadoOrderByAnioDescNombreDesc(EstadoPeriodoAcademico.ACTIVO);
        String periodoActual = activos.isEmpty() ? null : activos.get(0).getNombre();

        return new ResumenDashboard(totalEstudiantes, estudiantesActivos, totalProgramas, totalPlanes, periodoActual);
    }
}
