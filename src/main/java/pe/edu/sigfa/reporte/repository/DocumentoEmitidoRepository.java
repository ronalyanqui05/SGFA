package pe.edu.sigfa.reporte.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.edu.sigfa.reporte.domain.DocumentoEmitido;
import pe.edu.sigfa.reporte.domain.TipoDocumento;

public interface DocumentoEmitidoRepository extends JpaRepository<DocumentoEmitido, Long> {

    /** Para calcular el siguiente numero del correlativo de un tipo de documento (reinicia cada anio). */
    Optional<DocumentoEmitido> findTopByTipoAndAnioOrderByNumeroSecuencialDesc(TipoDocumento tipo, int anio);

    List<DocumentoEmitido> findAllByOrderByIdDesc();

    Optional<DocumentoEmitido> findByCorrelativo(String correlativo);
}
