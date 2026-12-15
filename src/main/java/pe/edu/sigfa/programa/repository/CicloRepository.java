package pe.edu.sigfa.programa.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.edu.sigfa.programa.domain.Ciclo;

public interface CicloRepository extends JpaRepository<Ciclo, Long> {

    List<Ciclo> findByPlanEstudioIdOrderByOrdenAsc(Long planEstudioId);

    /** Para resolver filas de importacion Excel (Fase 13). */
    Optional<Ciclo> findByPlanEstudioIdAndNumero(Long planEstudioId, int numero);

    boolean existsByPlanEstudioIdAndNumero(Long planEstudioId, int numero);

    boolean existsByPlanEstudioIdAndNumeroAndIdNot(Long planEstudioId, int numero, Long id);
}
