package pe.edu.sigfa.trayectoria.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.nota.repository.RegistroAcademicoRepository;
import pe.edu.sigfa.programa.domain.EstadoPlanEstudio;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.repository.PlanEstudioRepository;
import pe.edu.sigfa.programa.repository.ProgramaEstudioRepository;
import pe.edu.sigfa.trayectoria.domain.EstadoTrayectoria;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.repository.TrayectoriaRepository;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Abierto a cualquier usuario autenticado (ADMIN u OPERADOR), igual que
 * EstudianteService: es operacion diaria, no configuracion estructural.
 */
@Service
public class TrayectoriaService {

    private final TrayectoriaRepository trayectoriaRepository;
    private final EstudianteRepository estudianteRepository;
    private final ProgramaEstudioRepository programaEstudioRepository;
    private final PlanEstudioRepository planEstudioRepository;
    private final RegistroAcademicoRepository registroAcademicoRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public TrayectoriaService(TrayectoriaRepository trayectoriaRepository, EstudianteRepository estudianteRepository,
                               ProgramaEstudioRepository programaEstudioRepository,
                               PlanEstudioRepository planEstudioRepository,
                               RegistroAcademicoRepository registroAcademicoRepository, SesionActual sesionActual,
                               AuditoriaService auditoriaService) {
        this.trayectoriaRepository = trayectoriaRepository;
        this.estudianteRepository = estudianteRepository;
        this.programaEstudioRepository = programaEstudioRepository;
        this.planEstudioRepository = planEstudioRepository;
        this.registroAcademicoRepository = registroAcademicoRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public List<Trayectoria> listarPorEstudiante(Long estudianteId) {
        sesionActual.requerirAutenticacion();
        return trayectoriaRepository.findByEstudianteIdOrderByFechaInicioDesc(estudianteId);
    }

    public Optional<Trayectoria> obtenerActiva(Long estudianteId) {
        sesionActual.requerirAutenticacion();
        return trayectoriaRepository.findByEstudianteIdAndEstado(estudianteId, EstadoTrayectoria.ACTIVA);
    }

    @Transactional
    public Trayectoria iniciar(Long estudianteId, Long programaId, Long planEstudioId, LocalDate fechaInicio,
                                String observacion) {
        sesionActual.requerirAutenticacion();
        if (obtenerActiva(estudianteId).isPresent()) {
            throw new ValidacionException(
                    "El estudiante ya tiene una trayectoria activa. Use \"Cambiar de plan\" en vez de iniciar otra.");
        }

        Estudiante estudiante = estudianteRepository.findById(estudianteId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Estudiante no encontrado: id=" + estudianteId));
        PlanEstudio plan = validarProgramaYPlan(programaId, planEstudioId);

        Trayectoria trayectoria = new Trayectoria(estudiante, plan.getPrograma(), plan,
                fechaInicio != null ? fechaInicio : LocalDate.now(), observacion);
        trayectoriaRepository.save(trayectoria);
        registrarAuditoria("INICIAR_TRAYECTORIA", trayectoria, "plan=" + plan.getCodigo());
        return trayectoria;
    }

    @Transactional
    public Trayectoria cambiarPlan(Long estudianteId, Long nuevoProgramaId, Long nuevoPlanEstudioId,
                                    LocalDate fechaCambio, String observacion) {
        sesionActual.requerirAutenticacion();
        Trayectoria actual = obtenerActiva(estudianteId)
                .orElseThrow(() -> new ValidacionException("El estudiante no tiene una trayectoria activa que cambiar."));
        PlanEstudio nuevoPlan = validarProgramaYPlan(nuevoProgramaId, nuevoPlanEstudioId);
        LocalDate fecha = fechaCambio != null ? fechaCambio : LocalDate.now();

        actual.setEstado(EstadoTrayectoria.TRASLADADA);
        actual.setFechaFin(fecha);
        registrarAuditoria("CAMBIAR_PLAN_TRAYECTORIA_ANTERIOR", actual, "nuevo_plan=" + nuevoPlan.getCodigo());

        Trayectoria nueva = new Trayectoria(actual.getEstudiante(), nuevoPlan.getPrograma(), nuevoPlan, fecha, observacion);
        trayectoriaRepository.save(nueva);
        registrarAuditoria("CAMBIAR_PLAN_TRAYECTORIA_NUEVA", nueva, "plan_anterior_id=" + actual.getId());
        return nueva;
    }

    @Transactional
    public Trayectoria finalizar(Long id, LocalDate fechaFin, String observacion) {
        return cerrar(id, EstadoTrayectoria.FINALIZADA, fechaFin, observacion, "FINALIZAR_TRAYECTORIA");
    }

    @Transactional
    public Trayectoria retirar(Long id, LocalDate fechaFin, String observacion) {
        return cerrar(id, EstadoTrayectoria.RETIRADA, fechaFin, observacion, "RETIRAR_TRAYECTORIA");
    }

    /**
     * Corrige una trayectoria mal cargada (Programa/Plan/fecha/observacion
     * equivocados), sin importar su estado actual (ACTIVA, RETIRADA...) ni
     * si ya tiene notas registradas -- a diferencia de "cambiarPlan"
     * (pensado para un cambio real a futuro, que cierra la trayectoria
     * anterior y abre una nueva), esto reescribe la misma fila porque es
     * un error de carga, no un hecho academico nuevo. Si ya existen notas
     * contra el plan anterior, quedan igual (el usuario decide si las
     * corrige aparte en Registro de notas).
     */
    @Transactional
    public Trayectoria editar(Long id, Long programaId, Long planEstudioId, LocalDate fechaInicio, String observacion) {
        sesionActual.requerirAutenticacion();
        Trayectoria trayectoria = obtenerOLanzar(id);
        PlanEstudio plan = validarProgramaYPlan(programaId, planEstudioId);

        trayectoria.setPrograma(plan.getPrograma());
        trayectoria.setPlanEstudio(plan);
        trayectoria.setFechaInicio(fechaInicio != null ? fechaInicio : trayectoria.getFechaInicio());
        trayectoria.setObservacion(observacion);
        registrarAuditoria("EDITAR_TRAYECTORIA", trayectoria, "plan=" + plan.getCodigo());
        return trayectoria;
    }

    /**
     * Deshace un "Finalizar"/"Retirar" hecho por error: vuelve la
     * trayectoria a ACTIVA y limpia su fecha de fin. No se permite si el
     * estudiante ya tiene OTRA trayectoria activa (la invariante de "una
     * sola activa a la vez" que usan iniciar()/obtenerActiva() seguiria
     * rompiendose).
     */
    @Transactional
    public Trayectoria reactivar(Long id) {
        sesionActual.requerirAutenticacion();
        Trayectoria trayectoria = obtenerOLanzar(id);
        if (trayectoria.getEstado() == EstadoTrayectoria.ACTIVA) {
            return trayectoria;
        }
        trayectoriaRepository.findByEstudianteIdAndEstado(trayectoria.getEstudiante().getId(), EstadoTrayectoria.ACTIVA)
                .ifPresent(otra -> {
                    throw new ValidacionException(
                            "El estudiante ya tiene otra trayectoria activa (plan '" + otra.getPlanEstudio().getCodigo()
                                    + "'). Finalicela o retirela antes de reactivar esta.");
                });

        trayectoria.setEstado(EstadoTrayectoria.ACTIVA);
        trayectoria.setFechaFin(null);
        registrarAuditoria("REACTIVAR_TRAYECTORIA", trayectoria, null);
        return trayectoria;
    }

    /** Borrado real: tambien elimina las notas que esta trayectoria tuviera, para no dejarlas huerfanas. */
    @Transactional
    public void eliminar(Long id) {
        sesionActual.requerirAutenticacion();
        Trayectoria trayectoria = obtenerOLanzar(id);
        long notasEliminadas = registroAcademicoRepository.deleteByTrayectoriaId(id);
        registrarAuditoria("ELIMINAR_TRAYECTORIA", trayectoria,
                "plan=" + trayectoria.getPlanEstudio().getCodigo() + " notas_eliminadas=" + notasEliminadas);
        trayectoriaRepository.delete(trayectoria);
    }

    private Trayectoria obtenerOLanzar(Long id) {
        return trayectoriaRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Trayectoria no encontrada: id=" + id));
    }

    private Trayectoria cerrar(Long id, EstadoTrayectoria estado, LocalDate fechaFin, String observacion, String accion) {
        sesionActual.requerirAutenticacion();
        Trayectoria trayectoria = trayectoriaRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Trayectoria no encontrada: id=" + id));
        if (trayectoria.getEstado() != EstadoTrayectoria.ACTIVA) {
            throw new ValidacionException("Solo se puede cerrar una trayectoria activa.");
        }

        trayectoria.setEstado(estado);
        trayectoria.setFechaFin(fechaFin != null ? fechaFin : LocalDate.now());
        if (observacion != null && !observacion.isBlank()) {
            trayectoria.setObservacion(observacion);
        }
        registrarAuditoria(accion, trayectoria, null);
        return trayectoria;
    }

    private PlanEstudio validarProgramaYPlan(Long programaId, Long planEstudioId) {
        ProgramaEstudio programa = programaEstudioRepository.findById(programaId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Programa no encontrado: id=" + programaId));
        PlanEstudio plan = planEstudioRepository.findById(planEstudioId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Plan de estudio no encontrado: id=" + planEstudioId));
        if (!plan.getPrograma().getId().equals(programaId)) {
            throw new ValidacionException("El plan seleccionado no pertenece al programa indicado.");
        }
        if (!programa.isActivo()) {
            throw new ValidacionException("El programa seleccionado esta inactivo.");
        }
        if (plan.getEstado() != EstadoPlanEstudio.ACTIVO) {
            throw new ValidacionException("El plan seleccionado no esta activo.");
        }
        return plan;
    }

    private void registrarAuditoria(String accion, Trayectoria trayectoria, String detalle) {
        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, accion, "trayectorias_academicas", trayectoria.getId().toString(), detalle);
    }
}
