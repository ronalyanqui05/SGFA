package pe.edu.sigfa.ficha.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.ficha.domain.FichaGenerada;
import pe.edu.sigfa.ficha.repository.FichaGeneradaRepository;
import pe.edu.sigfa.institucion.domain.Institucion;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.nota.domain.RegistroAcademico;
import pe.edu.sigfa.nota.service.FilaRegistro;
import pe.edu.sigfa.periodo.service.OrdenPeriodo;
import pe.edu.sigfa.reporte.service.ReglasAcademicas;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.nota.service.ResultadoPromedio;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.repository.TrayectoriaRepository;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Motor de generacion de la ficha academica. Separa a proposito el
 * ensamblado de datos ({@link #construirDatos}, testeable sin
 * JasperReports) de dos flujos distintos (Fase 12):
 * <ul>
 *     <li>{@link #previsualizar}: renderiza sin correlativo ni efectos
 *     secundarios -- la plantilla muestra un aviso de "BORRADOR" en su
 *     lugar. El usuario puede repetirla tantas veces como quiera.</li>
 *     <li>{@link #confirmarYGuardar}: unica operacion que consume un
 *     numero correlativo y persiste el snapshot (archivo + fila en
 *     {@code fichas_generadas}); a partir de ahi la ficha es un documento
 *     oficial e inmutable, ver {@link FichaGenerada}.</li>
 * </ul>
 */
@Service
public class FichaService {

    private static final DateTimeFormatter FORMATO_ARCHIVO = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final DateTimeFormatter FORMATO_FECHA_FICHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final TrayectoriaRepository trayectoriaRepository;
    private final CicloService cicloService;
    private final RegistroAcademicoService registroAcademicoService;
    private final InstitucionService institucionService;
    private final FichaGeneradaRepository fichaGeneradaRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;
    private final Path documentsDir;

    public FichaService(TrayectoriaRepository trayectoriaRepository, CicloService cicloService,
                         RegistroAcademicoService registroAcademicoService, InstitucionService institucionService,
                         FichaGeneradaRepository fichaGeneradaRepository, SesionActual sesionActual,
                         AuditoriaService auditoriaService,
                         @Value("${sigfa.documents-dir}") String documentsDir) {
        this.trayectoriaRepository = trayectoriaRepository;
        this.cicloService = cicloService;
        this.registroAcademicoService = registroAcademicoService;
        this.institucionService = institucionService;
        this.fichaGeneradaRepository = fichaGeneradaRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
        this.documentsDir = Path.of(documentsDir);
    }

    public DatosFicha construirDatos(Long trayectoriaId) {
        sesionActual.requerirAutenticacion();
        Trayectoria trayectoria = trayectoriaRepository.findById(trayectoriaId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Trayectoria no encontrada: id=" + trayectoriaId));
        Institucion institucion = institucionService.obtenerPrincipal()
                .orElseThrow(() -> new ValidacionException("Configure primero los datos de la institucion."));

        List<Ciclo> ciclos = cicloService.listarPorPlan(trayectoria.getPlanEstudio().getId());
        // todas las notas de la trayectoria, por curso: sirven para saber si un curso se desaprobo antes y luego se aprobo
        Map<Long, List<RegistroAcademico>> intentos = registroAcademicoService.listarTodasDeTrayectoria(trayectoriaId).stream()
                .collect(java.util.stream.Collectors.groupingBy(r -> r.getPlanCurso().getId()));
        // primer ciclo con notas: los cursos de ciclos anteriores sin nota son de traslado (no pendientes)
        // (las convalidadas por traslado no cuentan: los cursos sin convalidar de esos ciclos siguen siendo de traslado)
        int cicloInicio = intentos.values().stream().flatMap(List::stream).filter(r -> r.getNotaFinal() != null)
                .filter(r -> !"CONVALIDADO".equals(r.getSituacion().getCodigo()))
                .mapToInt(r -> r.getPlanCurso().getCiclo().getNumero()).min().orElse(1);
        String etiquetaTraslado = cicloInicio > 1 ? etiquetaTraslado(trayectoria) : null;
        List<DatosCiclo> datosCiclos = ciclos.stream()
                .map(ciclo -> construirDatosCiclo(trayectoria, ciclo, intentos, cicloInicio, etiquetaTraslado))
                .toList();

        Estudiante estudiante = trayectoria.getEstudiante();
        String nombreCompleto = estudiante.getApellidoPaterno()
                + (estudiante.getApellidoMaterno() == null ? "" : " " + estudiante.getApellidoMaterno())
                + ", " + estudiante.getNombres();

        return new DatosFicha(institucion.getNombre(), institucion.getSiglas(), institucion.getDireccion(),
                logoSiExiste(institucion.getLogoPath()), nombreCompleto, estudiante.getDni(), estudiante.getCodigo(),
                trayectoria.getPrograma().getNombre(), trayectoria.getPlanEstudio().getCodigo(),
                trayectoria.getPlanEstudio().getNombre(), datosCiclos);
    }

    /**
     * Las fichas de varios estudiantes en un solo PDF (una tras otra, cada una con todos los ciclos y cursos de su plan),
     * para los reportes del grupo. Como la vista previa: no consume correlativo ni guarda nada, y en lugar del aviso de
     * borrador lleva la leyenda indicada (p. ej. "reporte interno").
     */
    public byte[] generarLote(List<Long> trayectoriaIds, String leyenda) {
        sesionActual.requerirAutenticacion();
        if (trayectoriaIds == null || trayectoriaIds.isEmpty()) {
            throw new ValidacionException("No hay estudiantes para generar las fichas.");
        }
        try (InputStream jrxml = getClass().getResourceAsStream("/reports/ficha-academica.jrxml")) {
            if (jrxml == null) {
                throw new SigfaException("No se encontro la plantilla de la ficha academica.");
            }
            JasperReport reporte = JasperCompileManager.compileReport(jrxml);   // se compila una sola vez para todo el lote
            JasperPrint lote = null;
            for (Long trayectoriaId : trayectoriaIds) {
                DatosFicha datos = construirDatos(trayectoriaId);
                Map<String, Object> parametros = parametros(datos, null);
                parametros.put("leyendaSinCorrelativo", leyenda);
                List<FilaFichaCiclo> filas = datos.ciclos().stream().flatMap(ciclo -> ciclo.filas().stream()).toList();
                JasperPrint ficha = JasperFillManager.fillReport(reporte, parametros, new JRBeanCollectionDataSource(filas));
                if (lote == null) {
                    lote = ficha;
                } else {
                    ficha.getPages().forEach(lote::addPage);
                }
            }
            return JasperExportManager.exportReportToPdf(lote);
        } catch (JRException | IOException e) {
            throw new SigfaException("No se pudieron generar las fichas.", e);
        }
    }

    /**
     * La ruta del logo solo se usa si el archivo existe: la base puede traer la ruta de otra PC (otro usuario de Windows) y
     * una imagen inexistente hace fallar TODA la ficha. Sin logo la ficha sale igual, solo que sin el escudo.
     */
    static String logoSiExiste(String ruta) {
        if (ruta == null || ruta.isBlank()) {
            return null;
        }
        try {
            return Files.isRegularFile(Path.of(ruta)) ? ruta : null;
        } catch (java.nio.file.InvalidPathException e) {
            return null;
        }
    }

    /** Vista previa sin efectos secundarios: no consume correlativo ni guarda nada. */
    public JasperPrint previsualizar(Long trayectoriaId) {
        sesionActual.requerirAutenticacion();
        return renderizar(trayectoriaId, null).print();
    }

    /**
     * Unica via para obtener una ficha oficial: asigna el siguiente numero
     * correlativo del anio en curso, re-renderiza el PDF con ese numero y
     * persiste tanto el archivo como la fila en {@code fichas_generadas}.
     * Transaccional para que la asignacion del correlativo (MAX + 1) y su
     * guardado sean atomicos; en una app monousuario con un solo hilo de
     * conexion a la BD esto basta para evitar duplicados.
     */
    @Transactional
    public FichaConfirmada confirmarYGuardar(Long trayectoriaId) {
        sesionActual.requerirAutenticacion();
        Trayectoria trayectoria = trayectoriaRepository.findById(trayectoriaId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Trayectoria no encontrada: id=" + trayectoriaId));

        int anio = LocalDate.now().getYear();
        int numeroSecuencial = fichaGeneradaRepository.findTopByAnioOrderByNumeroSecuencialDesc(anio)
                .map(f -> f.getNumeroSecuencial() + 1)
                .orElse(1);
        String correlativo = String.format("%06d-%d", numeroSecuencial, anio);

        RenderResult render = renderizar(trayectoriaId, correlativo);
        Path archivo = guardarArchivo(render.datos(), render.pdf());

        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        FichaGenerada ficha = new FichaGenerada(correlativo, numeroSecuencial, anio, trayectoria,
                archivo.toString(), actor);
        fichaGeneradaRepository.save(ficha);

        auditoriaService.registrar(actor, "GENERAR_FICHA", "trayectorias_academicas", trayectoriaId.toString(),
                "correlativo=" + correlativo + " archivo=" + archivo.getFileName());

        return new FichaConfirmada(ficha, render.print());
    }

    public List<FichaGenerada> listarPorTrayectoria(Long trayectoriaId) {
        sesionActual.requerirAutenticacion();
        return fichaGeneradaRepository.findByTrayectoriaIdOrderByFechaGeneracionDesc(trayectoriaId);
    }

    @Transactional
    public FichaGenerada anular(Long fichaGeneradaId, String motivo) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        if (motivo == null || motivo.isBlank()) {
            throw new ValidacionException("Indique el motivo de la anulacion.");
        }
        FichaGenerada ficha = fichaGeneradaRepository.findById(fichaGeneradaId)
                .orElseThrow(() -> new EntidadNoEncontradaException("Ficha no encontrada: id=" + fichaGeneradaId));
        ficha.anular(motivo);
        fichaGeneradaRepository.save(ficha);

        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, "ANULAR_FICHA", "fichas_generadas", fichaGeneradaId.toString(),
                "motivo=" + motivo);
        return ficha;
    }

    /** La fecha de emision es la del dia en que se genera la ficha, no la de fin de ningun periodo. */
    private String resolverFechaEmision() {
        return LocalDate.now().format(FORMATO_FECHA_FICHA);
    }

    private RenderResult renderizar(Long trayectoriaId, String correlativo) {
        DatosFicha datos = construirDatos(trayectoriaId);
        List<FilaFichaCiclo> filasPlanas = datos.ciclos().stream()
                .flatMap(ciclo -> ciclo.filas().stream())
                .toList();

        Map<String, Object> parametros = parametros(datos, correlativo);

        try (InputStream jrxml = getClass().getResourceAsStream("/reports/ficha-academica.jrxml")) {
            if (jrxml == null) {
                throw new SigfaException("No se encontro la plantilla de la ficha academica.");
            }
            JasperReport reporte = JasperCompileManager.compileReport(jrxml);
            JRBeanCollectionDataSource dataSource = new JRBeanCollectionDataSource(filasPlanas);
            JasperPrint print = JasperFillManager.fillReport(reporte, parametros, dataSource);

            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            JasperExportManager.exportReportToPdfStream(print, salida);
            byte[] pdf = salida.toByteArray();

            return new RenderResult(datos, pdf, print);
        } catch (JRException | IOException e) {
            throw new SigfaException("No se pudo generar la ficha academica.", e);
        }
    }

    private Map<String, Object> parametros(DatosFicha datos, String correlativo) {
        Map<String, Object> parametros = new HashMap<>();
        parametros.put("institucionNombre", datos.institucionNombre());
        parametros.put("institucionSiglas", datos.institucionSiglas());
        parametros.put("institucionDireccion", datos.institucionDireccion());
        parametros.put("logoPath", datos.logoPath());
        parametros.put("estudianteNombreCompleto", datos.estudianteNombreCompleto());
        parametros.put("estudianteDni", datos.estudianteDni());
        parametros.put("estudianteCodigo", datos.estudianteCodigo());
        parametros.put("programaNombre", datos.programaNombre());
        parametros.put("planNombre", datos.planNombre());
        parametros.put("fechaEmision", resolverFechaEmision());
        parametros.put("correlativo", correlativo);
        return parametros;
    }

    /** "TRASLADO INTERNO" si el estudiante tiene notas en otra trayectoria de este instituto (cambio de especialidad); si no, "TRASLADO EXTERNO". */
    private String etiquetaTraslado(Trayectoria trayectoria) {
        boolean interno = trayectoriaRepository.findByEstudianteIdOrderByFechaInicioDesc(trayectoria.getEstudiante().getId()).stream()
                .filter(t -> !t.getId().equals(trayectoria.getId()))
                .anyMatch(t -> registroAcademicoService.listarTodasDeTrayectoria(t.getId()).stream().anyMatch(r -> r.getNotaFinal() != null));
        return interno ? "TRASLADO INTERNO" : "TRASLADO EXTERNO";
    }

    private DatosCiclo construirDatosCiclo(Trayectoria trayectoria, Ciclo ciclo, Map<Long, List<RegistroAcademico>> intentos,
                                           int cicloInicio, String etiquetaTraslado) {
        List<FilaRegistro> filas = registroAcademicoService.listarVigentesPorCiclo(trayectoria.getId(), ciclo.getId());
        ResultadoPromedio promedio = registroAcademicoService.calcularPromedioCiclo(trayectoria.getId(), ciclo.getId());

        List<FilaFichaCiclo> filasFicha = filas.stream()
                .map(fila -> aFilaFicha(ciclo, fila, promedio, intentos, cicloInicio, etiquetaTraslado))
                .toList();
        return new DatosCiclo(ciclo.getNumero(), ciclo.getNombre(), filasFicha, promedio);
    }

    private FilaFichaCiclo aFilaFicha(Ciclo ciclo, FilaRegistro fila, ResultadoPromedio promedio,
                                       Map<Long, List<RegistroAcademico>> intentos, int cicloInicio, String etiquetaTraslado) {
        var registro = fila.registro();
        Curso curso = fila.planCurso().getCurso();
        Double nota = registro == null ? null : registro.getNotaFinal();
        Double ponderado = nota == null ? null : nota * curso.getCreditos();
        String observacion = registro == null ? null : registro.getObservacion();
        // Sin observacion escrita (p. ej. el numero de la resolucion), un curso aprobado que antes se desaprobo dice "S-" y el
        // periodo en que se subsano (p. ej. "S-2023-II").
        if ((observacion == null || observacion.isBlank()) && registro != null && nota != null
                && ReglasAcademicas.aprobada(nota)) {
            boolean desaprobadoAntes = intentos.getOrDefault(fila.planCurso().getId(), List.of()).stream()
                    .anyMatch(r -> !r.getId().equals(registro.getId()) && r.getNotaFinal() != null
                            && !ReglasAcademicas.aprobada(r.getNotaFinal())
                            && OrdenPeriodo.de(r.getPeriodo()) < OrdenPeriodo.de(registro.getPeriodo()));
            if (desaprobadoAntes) {
                observacion = "S-" + registro.getPeriodo().getNombre();
            }
        }
        // Sin nota en un ciclo anterior al primero con notas: el estudiante se traslado, no es un curso pendiente.
        if ((observacion == null || observacion.isBlank()) && nota == null && ciclo.getNumero() < cicloInicio) {
            observacion = etiquetaTraslado != null ? etiquetaTraslado : "TRASLADO EXTERNO";
        }
        // La ficha muestra la fecha de culminacion del periodo en que se
        // registro la nota (no la fecha en que se tipeo el registro ni la
        // de hoy); si la fila tiene una observacion, esta reemplaza a la
        // fecha en vez de mostrar ambas.
        String fecha = (registro == null || (observacion != null && !observacion.isBlank())
                || registro.getPeriodo().getFechaFin() == null)
                ? null : registro.getPeriodo().getFechaFin().format(FORMATO_FECHA_FICHA);

        return new FilaFichaCiclo(ciclo.getNumero(), ciclo.getNombre(), curso.getCodigo(), curso.getNombre(),
                curso.getCreditos(), nota, ponderado, fecha, observacion,
                promedio.promedio(), promedio.totalCreditos(), promedio.sumaPonderada());
    }

    private Path guardarArchivo(DatosFicha datos, byte[] pdf) {
        try {
            Files.createDirectories(documentsDir);
            String base = (datos.estudianteCodigo() != null ? datos.estudianteCodigo() : datos.estudianteNombreCompleto())
                    .toLowerCase(Locale.ROOT)
                    .replaceAll("[^a-z0-9]+", "_");
            String nombreArchivo = "ficha_" + base + "_" + java.time.LocalDateTime.now().format(FORMATO_ARCHIVO) + ".pdf";
            Path archivo = documentsDir.resolve(nombreArchivo);
            Files.write(archivo, pdf);
            return archivo;
        } catch (IOException e) {
            throw new SigfaException("No se pudo guardar el archivo de la ficha academica.", e);
        }
    }

    private record RenderResult(DatosFicha datos, byte[] pdf, JasperPrint print) {
    }
}
