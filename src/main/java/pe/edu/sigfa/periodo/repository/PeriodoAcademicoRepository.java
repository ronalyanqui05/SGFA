package pe.edu.sigfa.periodo.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.edu.sigfa.periodo.domain.EstadoPeriodoAcademico;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;

public interface PeriodoAcademicoRepository extends JpaRepository<PeriodoAcademico, Long> {

    /** Para resolver filas de importacion Excel (Fase 13). */
    Optional<PeriodoAcademico> findByNombre(String nombre);

    boolean existsByNombre(String nombre);

    boolean existsByNombreAndIdNot(String nombre, Long id);

    List<PeriodoAcademico> findByEstadoOrderByAnioDescNombreDesc(EstadoPeriodoAcademico estado);
}
