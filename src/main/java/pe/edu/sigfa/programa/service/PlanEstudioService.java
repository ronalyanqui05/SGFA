package pe.edu.sigfa.programa.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.programa.domain.EstadoPlanEstudio;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.repository.CicloRepository;
import pe.edu.sigfa.programa.repository.PlanEstudioRepository;
import pe.edu.sigfa.programa.repository.ProgramaEstudioRepository;
import pe.edu.sigfa.trayectoria.repository.TrayectoriaRepository;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

@Service
public class PlanEstudioService {

    private final PlanEstudioRepository planEstudioRepository;
    private final ProgramaEstudioRepository programaEstudioRepository;
    private final CicloRepository cicloRepository;
    private final TrayectoriaRepository trayectoriaRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public PlanEstudioService(PlanEstudioRepository planEstudioRepository,
                               ProgramaEstudioRepository programaEstudioRepository, CicloRepository cicloRepository,
                               TrayectoriaRepository trayectoriaRepository, SesionActual sesionActual,
                               AuditoriaService auditoriaService) {
        this.planEstudioRepository = planEstudioRepository;
        this.programaEstudioRepository = programaEstudioRepository;
        this.cicloRepository = cicloRepository;
        this.trayectoriaRepository = trayectoriaRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public List<PlanEstudio> listarPorPrograma(Long programaId) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        return planEstudioRepository.findByProgramaId(programaId);
    }

    @Transactional
    public PlanEstudio crear(Long programaId, String codigo, String nombre, LocalDate fechaInicio, LocalDate fechaFin) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        ProgramaEstudio programa = programaEstudioRepository.findById(programaId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Programa no encontrado: id=" + programaId));
        validarDatos(codigo, nombre, fechaInicio, fechaFin);
        if (planEstudioRepository.existsByProgramaIdAndCodigo(programaId, codigo)) {
            throw new ValidacionException("Ya existe un plan con el codigo '" + codigo + "' en este programa.");
        }

        PlanEstudio plan = new PlanEstudio(programa, codigo, nombre, fechaInicio, fechaFin);
        planEstudioRepository.save(plan);
        registrarAuditoria("CREAR_PLAN_ESTUDIO", plan, "codigo=" + codigo);
        return plan;
    }

    @Transactional
    public PlanEstudio editar(Long id, String codigo, String nombre, LocalDate fechaInicio, LocalDate fechaFin) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        validarDatos(codigo, nombre, fechaInicio, fechaFin);
        PlanEstudio plan = obtenerOLanzar(id);
        if (planEstudioRepository.existsByProgramaIdAndCodigoAndIdNot(plan.getPrograma().getId(), codigo, id)) {
            throw new ValidacionException("Ya existe un plan con el codigo '" + codigo + "' en este programa.");
        }

        plan.setCodigo(codigo);
        plan.setNombre(nombre);
        plan.setFechaInicio(fechaInicio);
        plan.setFechaFin(fechaFin);
        registrarAuditoria("EDITAR_PLAN_ESTUDIO", plan, "codigo=" + codigo);
        return plan;
    }

    @Transactional
    public PlanEstudio cambiarEstado(Long id, EstadoPlanEstudio estado) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        PlanEstudio plan = obtenerOLanzar(id);
        plan.setEstado(estado);
        registrarAuditoria("CAMBIAR_ESTADO_PLAN_ESTUDIO", plan, "estado=" + estado);
        return plan;
    }

    /**
     * Borrado real (no "cerrar"): solo se permite si el plan no tiene
     * ciclos ni estudiantes con trayectoria en el (ambos dejarian
     * registros huerfanos o violarian las llaves foraneas de la base).
     */
    @Transactional
    public void eliminar(Long id) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        PlanEstudio plan = obtenerOLanzar(id);
        if (!cicloRepository.findByPlanEstudioIdOrderByOrdenAsc(id).isEmpty()) {
            throw new ValidacionException(
                    "No se puede eliminar: el plan tiene ciclos registrados. Elimine primero sus ciclos.");
        }
        if (trayectoriaRepository.existsByPlanEstudioId(id)) {
            throw new ValidacionException(
                    "No se puede eliminar: hay estudiantes con trayectoria en este plan.");
        }
        registrarAuditoria("ELIMINAR_PLAN_ESTUDIO", plan, "codigo=" + plan.getCodigo());
        planEstudioRepository.delete(plan);
    }

    private PlanEstudio obtenerOLanzar(Long id) {
        return planEstudioRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Plan de estudio no encontrado: id=" + id));
    }

    private void validarDatos(String codigo, String nombre, LocalDate fechaInicio, LocalDate fechaFin) {
        if (codigo == null || codigo.isBlank()) {
            throw new ValidacionException("El codigo del plan es obligatorio.");
        }
        if (nombre == null || nombre.isBlank()) {
            throw new ValidacionException("El nombre del plan es obligatorio.");
        }
        if (fechaInicio != null && fechaFin != null && fechaFin.isBefore(fechaInicio)) {
            throw new ValidacionException("La fecha de fin no puede ser anterior a la fecha de inicio.");
        }
    }

    private void registrarAuditoria(String accion, PlanEstudio plan, String detalle) {
        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, accion, "planes_estudio", plan.getId().toString(), detalle);
    }
}
