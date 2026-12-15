package pe.edu.sigfa.programa.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.repository.CicloRepository;
import pe.edu.sigfa.programa.repository.PlanCursoRepository;
import pe.edu.sigfa.programa.repository.PlanEstudioRepository;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

@Service
public class CicloService {

    private final CicloRepository cicloRepository;
    private final PlanEstudioRepository planEstudioRepository;
    private final PlanCursoRepository planCursoRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public CicloService(CicloRepository cicloRepository, PlanEstudioRepository planEstudioRepository,
                         PlanCursoRepository planCursoRepository, SesionActual sesionActual,
                         AuditoriaService auditoriaService) {
        this.cicloRepository = cicloRepository;
        this.planEstudioRepository = planEstudioRepository;
        this.planCursoRepository = planCursoRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public List<Ciclo> listarPorPlan(Long planEstudioId) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        return cicloRepository.findByPlanEstudioIdOrderByOrdenAsc(planEstudioId);
    }

    @Transactional
    public Ciclo crear(Long planEstudioId, int numero, String nombre, int orden) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        PlanEstudio plan = planEstudioRepository.findById(planEstudioId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Plan de estudio no encontrado: id=" + planEstudioId));
        validarDatos(numero, nombre);
        if (cicloRepository.existsByPlanEstudioIdAndNumero(planEstudioId, numero)) {
            throw new ValidacionException("Ya existe el ciclo numero " + numero + " en este plan.");
        }

        Ciclo ciclo = new Ciclo(plan, numero, nombre, orden);
        cicloRepository.save(ciclo);
        registrarAuditoria("CREAR_CICLO", ciclo, "numero=" + numero);
        return ciclo;
    }

    @Transactional
    public Ciclo editar(Long id, int numero, String nombre, int orden) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        validarDatos(numero, nombre);
        Ciclo ciclo = obtenerOLanzar(id);
        if (cicloRepository.existsByPlanEstudioIdAndNumeroAndIdNot(ciclo.getPlanEstudio().getId(), numero, id)) {
            throw new ValidacionException("Ya existe el ciclo numero " + numero + " en este plan.");
        }

        ciclo.setNumero(numero);
        ciclo.setNombre(nombre);
        ciclo.setOrden(orden);
        registrarAuditoria("EDITAR_CICLO", ciclo, "numero=" + numero);
        return ciclo;
    }

    /**
     * Borrado real: solo se permite si el ciclo no tiene cursos asignados
     * (si los tuviera, podria haber notas registradas contra ellos --
     * {@code plan_cursos} es el paso obligado antes de cualquier nota, ver
     * RegistroAcademico).
     */
    @Transactional
    public void eliminar(Long id) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        Ciclo ciclo = obtenerOLanzar(id);
        if (!planCursoRepository.findByCicloIdOrderByOrdenAsc(id).isEmpty()) {
            throw new ValidacionException(
                    "No se puede eliminar: el ciclo tiene cursos asignados. Quitelos primero en \"Cursos por ciclo\".");
        }
        registrarAuditoria("ELIMINAR_CICLO", ciclo, "numero=" + ciclo.getNumero());
        cicloRepository.delete(ciclo);
    }

    private Ciclo obtenerOLanzar(Long id) {
        return cicloRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Ciclo no encontrado: id=" + id));
    }

    private void validarDatos(int numero, String nombre) {
        if (numero <= 0) {
            throw new ValidacionException("El numero de ciclo debe ser mayor que cero.");
        }
        if (nombre == null || nombre.isBlank()) {
            throw new ValidacionException("El nombre del ciclo es obligatorio.");
        }
    }

    private void registrarAuditoria(String accion, Ciclo ciclo, String detalle) {
        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, accion, "ciclos", ciclo.getId().toString(), detalle);
    }
}
