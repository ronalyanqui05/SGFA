package pe.edu.sigfa.reporte.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.institucion.domain.Institucion;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.reporte.domain.DocumentoEmitido;
import pe.edu.sigfa.reporte.domain.TipoDocumento;
import pe.edu.sigfa.reporte.repository.DocumentoEmitidoRepository;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Emite un reporte como documento oficial: le asigna un correlativo por tipo y anio ("OM-000001-2026"), le calcula un
 * codigo de verificacion, lo renderiza con logo, firmas y sello (PDF) y guarda el archivo como snapshot inmutable
 * junto con su fila en el historial. Es la version "para firmar" de los reportes internos.
 */
@Service
public class DocumentoOficialService {

    private static final DateTimeFormatter FORMATO_ARCHIVO = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private final DocumentoEmitidoRepository repositorio;
    private final ExportadorPdf exportadorPdf;
    private final InstitucionService institucionService;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;
    private final Path carpeta;

    public DocumentoOficialService(DocumentoEmitidoRepository repositorio, ExportadorPdf exportadorPdf,
                                    InstitucionService institucionService, SesionActual sesionActual,
                                    AuditoriaService auditoriaService, @Value("${sigfa.documents-dir}") String documentsDir) {
        this.repositorio = repositorio;
        this.exportadorPdf = exportadorPdf;
        this.institucionService = institucionService;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
        this.carpeta = Path.of(documentsDir).resolve("oficiales");
    }

    /**
     * Transaccional para que la asignacion del correlativo (MAX + 1) y el guardado sean atomicos (app monousuario,
     * mismo criterio que las fichas).
     */
    @Transactional
    public DocumentoEmitido emitir(TipoDocumento tipo, TablaReporte tabla) {
        sesionActual.requerirAutenticacion();
        Institucion institucion = institucionService.obtenerPrincipal()
                .orElseThrow(() -> new ValidacionException("Configure primero los datos de la institucion."));

        int anio = LocalDate.now().getYear();
        int numero = repositorio.findTopByTipoAndAnioOrderByNumeroSecuencialDesc(tipo, anio)
                .map(d -> d.getNumeroSecuencial() + 1).orElse(1);
        String correlativo = String.format("%s-%06d-%d", tipo.prefijo(), numero, anio);
        String codigo = codigoDe(tabla, correlativo);

        Path archivo;
        try {
            Files.createDirectories(carpeta);
            archivo = carpeta.resolve(correlativo.toLowerCase(Locale.ROOT) + "_" + LocalDateTime.now().format(FORMATO_ARCHIVO) + ".pdf");
        } catch (IOException e) {
            throw new SigfaException("No se pudo preparar la carpeta de documentos oficiales.", e);
        }
        String rutaLogo = institucion.getLogoPath();
        // si el archivo no existe (p. ej. la base viene de otra PC) el documento sale sin logo en vez de fallar
        Path logo = rutaLogo == null || rutaLogo.isBlank() || !Files.isRegularFile(Path.of(rutaLogo)) ? null : Path.of(rutaLogo);
        exportadorPdf.escribir(tabla, institucion.getNombre(), archivo, new ExportadorPdf.Oficial(correlativo, codigo, logo));

        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        DocumentoEmitido documento = new DocumentoEmitido(tipo, correlativo, numero, anio, tabla.titulo(), descripcion(tabla),
                codigo, archivo.toString(), actor);
        repositorio.save(documento);
        auditoriaService.registrar(actor, "EMITIR_DOCUMENTO", "documentos_emitidos", documento.getId().toString(),
                "correlativo=" + correlativo + " archivo=" + archivo.getFileName());
        return documento;
    }

    public List<DocumentoEmitido> listar() {
        sesionActual.requerirAutenticacion();
        return repositorio.findAllByOrderByIdDesc();
    }

    @Transactional
    public DocumentoEmitido anular(Long id, String motivo) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        if (motivo == null || motivo.isBlank()) {
            throw new ValidacionException("Indique el motivo de la anulacion.");
        }
        DocumentoEmitido documento = repositorio.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Documento no encontrado: id=" + id));
        documento.anular(motivo);
        repositorio.save(documento);
        auditoriaService.registrar(sesionActual.obtenerUsuarioActual().orElse(null), "ANULAR_DOCUMENTO", "documentos_emitidos",
                id.toString(), "correlativo=" + documento.getCorrelativo() + " motivo=" + motivo);
        return documento;
    }

    /** El documento con ese numero y codigo (sin importar guiones ni mayusculas), si existe: sirve para comprobar un papel. */
    public Optional<DocumentoEmitido> verificar(String correlativo, String codigo) {
        sesionActual.requerirAutenticacion();
        if (correlativo == null || codigo == null) {
            return Optional.empty();
        }
        String buscado = codigo.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        return repositorio.findByCorrelativo(correlativo.strip().toUpperCase(Locale.ROOT))
                .filter(d -> d.getCodigoVerificacion().replace("-", "").equals(buscado));
    }

    public Path archivo(DocumentoEmitido documento) {
        return Path.of(documento.getArchivoPath());
    }

    /** Los filtros del reporte (programa, plan, ciclo, periodo) menos la fecha de emision, para reconocerlo en el historial. */
    private static String descripcion(TablaReporte tabla) {
        return tabla.subtitulo().stream().filter(l -> !l.startsWith("Emitido:")).reduce((a, b) -> a + " | " + b).orElse("");
    }

    /** SHA-256 del contenido (titulo, filtros, columnas, filas) y el numero: 12 caracteres agrupados de a 4. */
    static String codigoDe(TablaReporte tabla, String correlativo) {
        StringBuilder contenido = new StringBuilder(tabla.titulo()).append('\n').append(correlativo).append('\n');
        tabla.subtitulo().stream().filter(l -> !l.startsWith("Emitido:")).forEach(l -> contenido.append(l).append('\n'));
        contenido.append(String.join("|", tabla.columnas())).append('\n');
        tabla.filas().forEach(f -> contenido.append(String.join("|", f)).append('\n'));
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(contenido.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02X", b));
            }
            String doce = hex.substring(0, 12);
            return doce.substring(0, 4) + "-" + doce.substring(4, 8) + "-" + doce.substring(8, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new SigfaException("No se pudo calcular el codigo de verificacion.", e);
        }
    }
}
