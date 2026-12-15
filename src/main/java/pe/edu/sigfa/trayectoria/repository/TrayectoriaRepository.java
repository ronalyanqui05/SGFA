package pe.edu.sigfa.trayectoria.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.edu.sigfa.trayectoria.domain.EstadoTrayectoria;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;

public interface TrayectoriaRepository extends JpaRepository<Trayectoria, Long> {

    List<Trayectoria> findByEstudianteIdOrderByFechaInicioDesc(Long estudianteId);

    Optional<Trayectoria> findByEstudianteIdAndEstado(Long estudianteId, EstadoTrayectoria estado);

    /** Para el orden de merito (Fase 14): solo estudiantes con trayectoria activa en ese plan. */
    List<Trayectoria> findByPlanEstudioIdAndEstado(Long planEstudioId, EstadoTrayectoria estado);

    /** Para bloquear la eliminacion de un plan que algun estudiante ya cursa (o curso). */
    boolean existsByPlanEstudioId(Long planEstudioId);
}
