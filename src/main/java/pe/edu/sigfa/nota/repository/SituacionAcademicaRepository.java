package pe.edu.sigfa.nota.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.edu.sigfa.nota.domain.SituacionAcademica;

public interface SituacionAcademicaRepository extends JpaRepository<SituacionAcademica, Long> {

    List<SituacionAcademica> findByActivoTrueOrderByNombreAsc();

    /** Para resolver filas de importacion Excel (Fase 13). */
    Optional<SituacionAcademica> findByCodigo(String codigo);
}
