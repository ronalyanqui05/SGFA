package pe.edu.sigfa.programa.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.edu.sigfa.programa.domain.PlanEstudio;

public interface PlanEstudioRepository extends JpaRepository<PlanEstudio, Long> {

    List<PlanEstudio> findByProgramaId(Long programaId);

    /** Para resolver filas de importacion Excel (Fase 13). */
    Optional<PlanEstudio> findByProgramaIdAndCodigo(Long programaId, String codigo);

    boolean existsByProgramaIdAndCodigo(Long programaId, String codigo);

    boolean existsByProgramaIdAndCodigoAndIdNot(Long programaId, String codigo, Long id);
}
