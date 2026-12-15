package pe.edu.sigfa.ficha.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.edu.sigfa.ficha.domain.FichaGenerada;

public interface FichaGeneradaRepository extends JpaRepository<FichaGenerada, Long> {

    List<FichaGenerada> findByTrayectoriaIdOrderByFechaGeneracionDesc(Long trayectoriaId);

    /** Para calcular el siguiente numero_secuencial del correlativo (reinicia cada anio). */
    Optional<FichaGenerada> findTopByAnioOrderByNumeroSecuencialDesc(int anio);
}
