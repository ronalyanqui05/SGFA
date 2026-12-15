package pe.edu.sigfa.programa.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pe.edu.sigfa.programa.domain.PlanCurso;

public interface PlanCursoRepository extends JpaRepository<PlanCurso, Long> {

    List<PlanCurso> findByCicloIdOrderByOrdenAsc(Long cicloId);

    /** Igual que {@link #findByCicloIdOrderByOrdenAsc} pero con curso, ciclo y plan ya cargados (sin consultas por fila). */
    @Query("select pc from PlanCurso pc join fetch pc.curso join fetch pc.ciclo join fetch pc.planEstudio "
            + "where pc.ciclo.id = :cicloId order by pc.orden asc")
    List<PlanCurso> findConDetallePorCiclo(@Param("cicloId") Long cicloId);

    /** Los cursos del plan indicados por id, con curso, ciclo y plan ya cargados (sin consultas por fila). */
    @Query("select pc from PlanCurso pc join fetch pc.curso join fetch pc.ciclo join fetch pc.planEstudio "
            + "where pc.id in :ids")
    List<PlanCurso> findConDetallePorIds(@Param("ids") java.util.Collection<Long> ids);

    /** Todos los cursos de un plan, con curso, ciclo y plan ya cargados (sin consultas por fila). */
    @Query("select pc from PlanCurso pc join fetch pc.curso join fetch pc.ciclo join fetch pc.planEstudio "
            + "where pc.planEstudio.id = :planId order by pc.ciclo.orden asc, pc.orden asc")
    List<PlanCurso> findConDetallePorPlan(@Param("planId") Long planId);

    /** Para resolver filas de importacion Excel (Fase 13): el curso asignado a ese ciclo. */
    Optional<PlanCurso> findByCicloIdAndCursoId(Long cicloId, Long cursoId);

    boolean existsByPlanEstudioIdAndCicloIdAndCursoId(Long planEstudioId, Long cicloId, Long cursoId);
}
