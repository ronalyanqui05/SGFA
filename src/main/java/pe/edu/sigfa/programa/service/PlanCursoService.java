package pe.edu.sigfa.programa.service;

import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.repository.CicloRepository;
import pe.edu.sigfa.programa.repository.CursoRepository;
import pe.edu.sigfa.programa.repository.PlanCursoRepository;
import pe.edu.sigfa.programa.repository.PlanEstudioRepository;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * A diferencia de programas/planes/ciclos/cursos (solo activar/desactivar),
 * PlanCurso es una tabla de asociacion pura -- si todavia no tiene
 * registros_academicos colgando, quitar() borra fisicamente sin problema.
 */
@Service
public class PlanCursoService {

    private final PlanCursoRepository planCursoRepository;
    private final PlanEstudioRepository planEstudioRepository;
    private final CicloRepository cicloRepository;
    private final CursoRepository cursoRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public PlanCursoService(PlanCursoRepository planCursoRepository, PlanEstudioRepository planEstudioRepository,
                             CicloRepository cicloRepository, CursoRepository cursoRepository,
                             SesionActual sesionActual, AuditoriaService auditoriaService) {
        this.planCursoRepository = planCursoRepository;
        this.planEstudioRepository = planEstudioRepository;
        this.cicloRepository = cicloRepository;
        this.cursoRepository = cursoRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public List<PlanCurso> listarPorCiclo(Long cicloId) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        return planCursoRepository.findByCicloIdOrderByOrdenAsc(cicloId);
    }

    @Transactional
    public PlanCurso asignar(Long planEstudioId, Long cicloId, Long cursoId, int orden, boolean obligatorio) {
        sesionActual.requerirRol(RolUsuario.ADMIN);

        PlanEstudio plan = planEstudioRepository.findById(planEstudioId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Plan de estudio no encontrado: id=" + planEstudioId));
        Ciclo ciclo = cicloRepository.findById(cicloId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Ciclo no encontrado: id=" + cicloId));
        Curso curso = cursoRepository.findById(cursoId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Curso no encontrado: id=" + cursoId));

        if (!ciclo.getPlanEstudio().getId().equals(planEstudioId)) {
            throw new ValidacionException("El ciclo seleccionado no pertenece al plan de estudio indicado.");
        }
        if (planCursoRepository.existsByPlanEstudioIdAndCicloIdAndCursoId(planEstudioId, cicloId, cursoId)) {
            throw new ValidacionException("Ese curso ya esta asignado a este ciclo.");
        }

        PlanCurso planCurso = new PlanCurso(plan, ciclo, curso, orden, obligatorio);
        planCursoRepository.save(planCurso);
        registrarAuditoria("ASIGNAR_CURSO_CICLO", planCurso, "curso=" + curso.getCodigo() + ", ciclo=" + ciclo.getNumero());
        return planCurso;
    }

    @Transactional
    public void quitar(Long id) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        PlanCurso planCurso = planCursoRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Asignacion no encontrada: id=" + id));

        try {
            planCursoRepository.delete(planCurso);
            planCursoRepository.flush();
        } catch (DataAccessException e) {
            // sqlite-jdbc no reporta un SQLState util para esta violacion de
            // FK (llega como Types#null), asi que Spring no siempre la
            // traduce a DataIntegrityViolationException especificamente --
            // a veces queda como JpaSystemException generico. Se captura el
            // supertipo comun y se asume violacion de integridad, que es el
            // unico motivo realista por el que este delete podria fallar.
            throw new ValidacionException(
                    "No se puede quitar: ya existen notas registradas para este curso en este ciclo.");
        }

        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, "QUITAR_CURSO_CICLO", "plan_cursos", id.toString(), null);
    }

    private void registrarAuditoria(String accion, PlanCurso planCurso, String detalle) {
        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, accion, "plan_cursos", planCurso.getId().toString(), detalle);
    }
}
