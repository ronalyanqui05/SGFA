package pe.edu.sigfa.institucion.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.edu.sigfa.institucion.domain.Institucion;

public interface InstitucionRepository extends JpaRepository<Institucion, Long> {
}
