package pe.edu.sigfa.programa.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.edu.sigfa.programa.domain.Curso;

public interface CursoRepository extends JpaRepository<Curso, Long> {

    /** Para resolver filas de importacion Excel (Fase 13). */
    Optional<Curso> findByCodigo(String codigo);

    boolean existsByCodigo(String codigo);

    boolean existsByCodigoAndIdNot(String codigo, Long id);
}
