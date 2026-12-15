package pe.edu.sigfa.nota.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.edu.sigfa.nota.domain.RegistroAcademico;

public interface RegistroAcademicoRepository extends JpaRepository<RegistroAcademico, Long> {

    Optional<RegistroAcademico> findByTrayectoriaIdAndPlanCursoIdAndPeriodoId(
            Long trayectoriaId, Long planCursoId, Long periodoId);

    List<RegistroAcademico> findByTrayectoriaIdAndPeriodoId(Long trayectoriaId, Long periodoId);

    /** Las notas de una trayectoria en un periodo, con curso, ciclo, plan y situacion ya cargados (sin consultas por fila). */
    @Query("select r from RegistroAcademico r join fetch r.planCurso pc join fetch pc.curso join fetch pc.ciclo "
            + "join fetch pc.planEstudio join fetch r.situacion join fetch r.periodo join fetch r.trayectoria "
            + "left join fetch r.usuario where r.trayectoria.id = :trayectoriaId and r.periodo.id = :periodoId")
    List<RegistroAcademico> findConDetalleDeTrayectoriaEnPeriodo(@Param("trayectoriaId") Long trayectoriaId,
                                                                  @Param("periodoId") Long periodoId);

    /** Todas las notas de una trayectoria, la mas reciente primero (por id, ver nota de abajo), con detalle ya cargado. */
    @Query("select r from RegistroAcademico r join fetch r.planCurso pc join fetch pc.curso join fetch pc.ciclo "
            + "join fetch pc.planEstudio join fetch r.situacion join fetch r.periodo join fetch r.trayectoria "
            + "left join fetch r.usuario where r.trayectoria.id = :trayectoriaId order by r.id desc")
    List<RegistroAcademico> findConDetalleDeTrayectoria(@Param("trayectoriaId") Long trayectoriaId);

    /**
     * El registro vigente de un curso para una trayectoria, sin filtrar por
     * periodo (ver Ficha, Fase 10). Se ordena por id (no por fechaRegistro,
     * que es un LocalDate de solo dia: dos registros creados el mismo dia
     * -- p.ej. una correccion en la misma sesion -- quedarian empatados y
     * el orden dejaria de ser determinista) porque id crece monotonamente
     * con el orden real de insercion.
     */
    Optional<RegistroAcademico> findFirstByTrayectoriaIdAndPlanCursoIdOrderByIdDesc(
            Long trayectoriaId, Long planCursoId);

    /**
     * Todas las notas de un plan en un periodo, con estudiante, curso del plan, ciclo y situacion ya cargados (un solo
     * viaje a la base, sin consultas por fila): es lo que usan los reportes (acta, resultados, riesgo, cobertura).
     */
    @Query("select r from RegistroAcademico r join fetch r.trayectoria t join fetch t.estudiante "
            + "join fetch r.planCurso pc join fetch pc.curso join fetch pc.ciclo join fetch r.situacion "
            + "where r.periodo.id = :periodoId and t.planEstudio.id = :planId and r.situacion.codigo <> 'CONVALIDADO'")
    List<RegistroAcademico> findParaReporte(@Param("planId") Long planId, @Param("periodoId") Long periodoId);

    /** Igual que {@link #findParaReporte} pero de todos los periodos (el orden de merito acumulado o por ciclo). */
    @Query("select r from RegistroAcademico r join fetch r.trayectoria t join fetch t.estudiante "
            + "join fetch r.planCurso pc join fetch pc.curso join fetch pc.ciclo join fetch r.situacion "
            + "where t.planEstudio.id = :planId")
    List<RegistroAcademico> findTodosDelPlan(@Param("planId") Long planId);

    /** Igual que {@link #findTodosDelPlan} pero con el periodo ya cargado: el historial de desaprobados lo necesita por fila. */
    @Query("select r from RegistroAcademico r join fetch r.trayectoria t join fetch t.estudiante "
            + "join fetch r.planCurso pc join fetch pc.curso join fetch pc.ciclo join fetch r.periodo "
            + "where t.planEstudio.id = :planId")
    List<RegistroAcademico> findHistorialDelPlan(@Param("planId") Long planId);

    /** El ultimo periodo (por anio y semestre) que tiene al menos una nota: ver ReporteService#ultimoPeriodoConNotas. */
    @Query("select distinct r.periodo.id from RegistroAcademico r where r.notaFinal is not null")
    List<Long> findIdsDePeriodosConNotas();

    boolean existsByTrayectoriaId(Long trayectoriaId);

    /** Para eliminar una trayectoria (TrayectoriaService.eliminar): primero sus notas, sin dejar huerfanas. */
    long deleteByTrayectoriaId(Long trayectoriaId);
}
