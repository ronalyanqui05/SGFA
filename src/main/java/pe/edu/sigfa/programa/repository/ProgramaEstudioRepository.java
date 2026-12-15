package pe.edu.sigfa.programa.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.edu.sigfa.programa.domain.ProgramaEstudio;

public interface ProgramaEstudioRepository extends JpaRepository<ProgramaEstudio, Long> {

    /** Para resolver filas de importacion Excel (Fase 13); SIGFA es de una sola institucion, ver ProgramaEstudioService. */
    Optional<ProgramaEstudio> findByCodigo(String codigo);

    boolean existsByInstitucionIdAndCodigo(Long institucionId, String codigo);

    boolean existsByInstitucionIdAndCodigoAndIdNot(Long institucionId, String codigo, Long id);
}
