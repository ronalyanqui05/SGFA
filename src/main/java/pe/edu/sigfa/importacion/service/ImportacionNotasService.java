package pe.edu.sigfa.importacion.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.repository.SituacionAcademicaRepository;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.repository.PeriodoAcademicoRepository;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.repository.CicloRepository;
import pe.edu.sigfa.programa.repository.CursoRepository;
import pe.edu.sigfa.programa.repository.PlanCursoRepository;
import pe.edu.sigfa.programa.repository.PlanEstudioRepository;
import pe.edu.sigfa.programa.repository.ProgramaEstudioRepository;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Importacion masiva de registros academicos desde un .xlsx (Fase 13).
 * Cubre a la vez los otros dos casos de uso pedidos ademas de la
 * matricula simple ({@link ImportacionEstudiantesService}):
 * <ul>
 *     <li><b>Notas de estudiantes ya existentes</b>: si las columnas de
 *     Programa/Plan quedan vacias, se usa la trayectoria activa del
 *     estudiante (debe existir).</li>
 *     <li><b>Migracion historica completa</b>: si el estudiante no
 *     existe se crea con los datos de la fila, y si no tiene trayectoria
 *     activa se inicia una en el Programa/Plan indicados -- todo en la
 *     misma pasada, fila por fila, sin necesidad de un formato separado.</li>
 * </ul>
 * Programa, Plan, Ciclo, Curso, Periodo y Situacion son catalogos
 * estructurales (Fase 5) que esta importacion nunca crea, solo resuelve
 * por codigo: deben configurarse antes desde "Catalogos academicos".
 *
 * <p>Cada fila se resuelve de forma independiente; las validas se
 * agrupan por (trayectoria, periodo) para reutilizar
 * {@link RegistroAcademicoService#guardarMasivo}, que ya trae la
 * semantica de "solo crea/edita si la nota o situacion cambiaron" y la
 * auditoria por registro.</p>
 *
 * <p>Columnas esperadas (fila 1 = cabecera): Codigo Estudiante, DNI,
 * Apellido Paterno, Apellido Materno, Nombres, Programa (codigo), Plan
 * (codigo), Fecha Inicio Trayectoria, Ciclo (numero), Curso (codigo),
 * Periodo (nombre), Nota, Situacion (codigo), Observacion. Programa/Plan
 * y Fecha Inicio Trayectoria solo se usan cuando hace falta iniciar una
 * trayectoria nueva (estudiante nuevo, o uno existente sin trayectoria
 * activa) -- si el estudiante ya tiene una activa se ignoran y se
 * reutiliza esa.</p>
 */
@Service
public class ImportacionNotasService {

    static final int COLUMNAS = 14;

    private final EstudianteRepository estudianteRepository;
    private final EstudianteService estudianteService;
    private final TrayectoriaService trayectoriaService;
    private final ProgramaEstudioRepository programaEstudioRepository;
    private final PlanEstudioRepository planEstudioRepository;
    private final CicloRepository cicloRepository;
    private final CursoRepository cursoRepository;
    private final PlanCursoRepository planCursoRepository;
    private final PeriodoAcademicoRepository periodoAcademicoRepository;
    private final SituacionAcademicaRepository situacionAcademicaRepository;
    private final RegistroAcademicoService registroAcademicoService;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public ImportacionNotasService(EstudianteRepository estudianteRepository, EstudianteService estudianteService,
                                    TrayectoriaService trayectoriaService,
                                    ProgramaEstudioRepository programaEstudioRepository,
                                    PlanEstudioRepository planEstudioRepository, CicloRepository cicloRepository,
                                    CursoRepository cursoRepository, PlanCursoRepository planCursoRepository,
                                    PeriodoAcademicoRepository periodoAcademicoRepository,
                                    SituacionAcademicaRepository situacionAcademicaRepository,
                                    RegistroAcademicoService registroAcademicoService, SesionActual sesionActual,
                                    AuditoriaService auditoriaService) {
        this.estudianteRepository = estudianteRepository;
        this.estudianteService = estudianteService;
        this.trayectoriaService = trayectoriaService;
        this.programaEstudioRepository = programaEstudioRepository;
        this.planEstudioRepository = planEstudioRepository;
        this.cicloRepository = cicloRepository;
        this.cursoRepository = cursoRepository;
        this.planCursoRepository = planCursoRepository;
        this.periodoAcademicoRepository = periodoAcademicoRepository;
        this.situacionAcademicaRepository = situacionAcademicaRepository;
        this.registroAcademicoService = registroAcademicoService;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public ResultadoImportacion importar(Path archivo) {
        return importar(archivo, ProgresoImportacion.NINGUNO);
    }

    /** La lectura del Excel cuenta como el 40% del avance y el guardado por grupos como el 60% restante. */
    public ResultadoImportacion importar(Path archivo, ProgresoImportacion progreso) {
        sesionActual.requerirAutenticacion();

        List<ErrorImportacion> errores = new ArrayList<>();
        Map<GrupoClave, List<FilaConItem>> grupos = new LinkedHashMap<>();
        int totalFilas = 0;

        try (InputStream entrada = Files.newInputStream(archivo);
             Workbook libro = new XSSFWorkbook(entrada)) {
            Sheet hoja = libro.getSheetAt(0);
            int ultimaFila = Math.max(1, hoja.getLastRowNum() + 1);
            progreso.avance(0, "Leyendo el archivo...");

            int numeroFila = 1;
            while (true) {
                numeroFila++;
                Row fila = hoja.getRow(numeroFila - 1);
                if (LectorExcel.filaVacia(fila, COLUMNAS)) {
                    break;
                }
                totalFilas++;
                try {
                    FilaResuelta resuelta = resolverFila(fila);
                    grupos.computeIfAbsent(resuelta.grupo(), g -> new ArrayList<>())
                            .add(new FilaConItem(numeroFila, resuelta.item()));
                } catch (SigfaException | IllegalArgumentException e) {
                    errores.add(new ErrorImportacion(numeroFila, e.getMessage()));
                }
                progreso.avance(0.4 * Math.min(1.0, (double) numeroFila / ultimaFila),
                        "Leyendo fila " + numeroFila + " de " + ultimaFila);
            }
        } catch (IOException e) {
            throw new SigfaException("No se pudo leer el archivo Excel.", e);
        }

        int exitosas = 0;
        int gruposHechos = 0;
        for (Map.Entry<GrupoClave, List<FilaConItem>> grupo : grupos.entrySet()) {
            List<ItemNota> items = grupo.getValue().stream().map(FilaConItem::item).toList();
            try {
                registroAcademicoService.guardarMasivo(grupo.getKey().trayectoriaId(), grupo.getKey().periodoId(), items);
                exitosas += items.size();
            } catch (SigfaException e) {
                for (FilaConItem filaConItem : grupo.getValue()) {
                    errores.add(new ErrorImportacion(filaConItem.numeroFila(), e.getMessage()));
                }
            }
            gruposHechos++;
            progreso.avance(0.4 + 0.6 * gruposHechos / grupos.size(),
                    "Guardando notas: " + gruposHechos + " de " + grupos.size() + " estudiantes/periodos");
        }

        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, "IMPORTAR_NOTAS", "registros_academicos", null,
                "total=" + totalFilas + ", exitosas=" + exitosas + ", errores=" + errores.size());

        return new ResultadoImportacion(totalFilas, exitosas, errores);
    }

    private FilaResuelta resolverFila(Row fila) {
        Estudiante estudiante = resolverEstudiante(fila);
        Trayectoria trayectoria = resolverTrayectoria(fila, estudiante);

        Integer numeroCiclo = LectorExcel.entero(fila, 8);
        if (numeroCiclo == null) {
            throw new IllegalArgumentException("Falta el numero de ciclo.");
        }
        Ciclo ciclo = cicloRepository.findByPlanEstudioIdAndNumero(trayectoria.getPlanEstudio().getId(), numeroCiclo)
                .orElseThrow(() -> new ValidacionException("El ciclo " + numeroCiclo
                        + " no existe en el plan '" + trayectoria.getPlanEstudio().getCodigo() + "'."));

        String codigoCurso = LectorExcel.textoObligatorio(fila, 9, "Curso");
        Curso curso = cursoRepository.findByCodigo(codigoCurso)
                .orElseThrow(() -> new ValidacionException("El curso '" + codigoCurso + "' no existe."));

        PlanCurso planCurso = planCursoRepository.findByCicloIdAndCursoId(ciclo.getId(), curso.getId())
                .orElseThrow(() -> new ValidacionException("El curso '" + codigoCurso
                        + "' no esta asignado al ciclo " + numeroCiclo + " en este plan."));

        String nombrePeriodo = LectorExcel.textoObligatorio(fila, 10, "Periodo");
        PeriodoAcademico periodo = periodoAcademicoRepository.findByNombre(nombrePeriodo)
                .orElseThrow(() -> new ValidacionException("El periodo '" + nombrePeriodo + "' no existe."));

        Double nota = LectorExcel.decimal(fila, 11);
        if (nota != null && (nota < 0 || nota > 20)) {
            throw new IllegalArgumentException("La nota debe estar entre 0 y 20.");
        }

        String codigoSituacion = LectorExcel.textoObligatorio(fila, 12, "Situacion");
        SituacionAcademica situacion = situacionAcademicaRepository.findByCodigo(codigoSituacion)
                .orElseThrow(() -> new ValidacionException("La situacion '" + codigoSituacion + "' no existe."));

        String observacion = LectorExcel.texto(fila, 13);

        ItemNota item = new ItemNota(planCurso.getId(), nota, situacion.getId(), observacion);
        return new FilaResuelta(new GrupoClave(trayectoria.getId(), periodo.getId()), item);
    }

    private Estudiante resolverEstudiante(Row fila) {
        String codigo = LectorExcel.texto(fila, 0);
        String dni = LectorExcel.texto(fila, 1);

        if (codigo != null) {
            var existente = estudianteRepository.findByCodigo(codigo);
            if (existente.isPresent()) {
                return existente.get();
            }
        }
        if (dni != null) {
            var existente = estudianteRepository.findByDni(dni);
            if (existente.isPresent()) {
                return existente.get();
            }
        }
        if (codigo == null && dni == null) {
            throw new IllegalArgumentException("Falta el codigo o el DNI del estudiante.");
        }

        String apellidoPaterno = LectorExcel.textoObligatorio(fila, 2, "Apellido Paterno (estudiante nuevo)");
        String apellidoMaterno = LectorExcel.texto(fila, 3);
        String nombres = LectorExcel.textoObligatorio(fila, 4, "Nombres (estudiante nuevo)");

        return estudianteService.crear(codigo, dni, nombres, apellidoPaterno, apellidoMaterno, null, null, null,
                null, null);
    }

    private Trayectoria resolverTrayectoria(Row fila, Estudiante estudiante) {
        String codigoPrograma = LectorExcel.texto(fila, 5);
        String codigoPlan = LectorExcel.texto(fila, 6);

        if (codigoPrograma == null && codigoPlan == null) {
            return trayectoriaService.obtenerActiva(estudiante.getId())
                    .orElseThrow(() -> new ValidacionException(
                            "El estudiante no tiene una trayectoria activa; indique Programa y Plan para iniciar una."));
        }

        String codigoProgramaEfectivo = LectorExcel.textoObligatorio(fila, 5, "Programa");
        String codigoPlanEfectivo = LectorExcel.textoObligatorio(fila, 6, "Plan");

        ProgramaEstudio programa = programaEstudioRepository.findByCodigo(codigoProgramaEfectivo)
                .orElseThrow(() -> new ValidacionException("El programa '" + codigoProgramaEfectivo + "' no existe."));
        PlanEstudio plan = planEstudioRepository.findByProgramaIdAndCodigo(programa.getId(), codigoPlanEfectivo)
                .orElseThrow(() -> new ValidacionException("El plan '" + codigoPlanEfectivo
                        + "' no existe en el programa '" + codigoProgramaEfectivo + "'."));

        LocalDate fechaInicio = LectorExcel.fecha(fila, 7);

        return trayectoriaService.obtenerActiva(estudiante.getId())
                .map(activa -> {
                    if (!activa.getPlanEstudio().getId().equals(plan.getId())) {
                        throw new ValidacionException("El estudiante ya tiene una trayectoria activa en el plan '"
                                + activa.getPlanEstudio().getCodigo() + "', distinto al indicado en la fila.");
                    }
                    return activa;
                })
                .orElseGet(() -> trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan.getId(),
                        fechaInicio, "Importado desde Excel"));
    }

    private record GrupoClave(Long trayectoriaId, Long periodoId) {
    }

    private record FilaResuelta(GrupoClave grupo, ItemNota item) {
    }

    private record FilaConItem(int numeroFila, ItemNota item) {
    }
}
