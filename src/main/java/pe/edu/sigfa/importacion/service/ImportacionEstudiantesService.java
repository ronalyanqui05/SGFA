package pe.edu.sigfa.importacion.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.domain.Sexo;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.repository.PlanEstudioRepository;
import pe.edu.sigfa.programa.repository.ProgramaEstudioRepository;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Matricula masiva de estudiantes desde un .xlsx (Fase 13, primer caso de
 * uso de importacion: "todavia no tienen notas, solo hay que darlos de
 * alta"). Cada fila se procesa de forma independiente reutilizando
 * {@link EstudianteService#crear}, que ya valida datos obligatorios y
 * duplicados por codigo/DNI -- una fila invalida no aborta las demas,
 * solo queda registrada en {@link ResultadoImportacion#errores()}.
 *
 * <p>Columnas esperadas (fila 1 = cabecera, se ignora su contenido):
 * Codigo, DNI, Apellido Paterno, Apellido Materno, Nombres, Sexo (M/F),
 * Fecha Nacimiento (AAAA-MM-DD), Direccion, Telefono, Correo, Programa
 * (codigo), Plan (codigo), Fecha Inicio Trayectoria. Las ultimas tres son
 * opcionales -- si Programa/Plan traen dato, el estudiante recien creado
 * queda matriculado de una vez en ese plan (se le inicia la trayectoria,
 * misma logica que {@link ImportacionNotasService}); si quedan vacias,
 * el estudiante se crea sin trayectoria y se le asigna un plan despues
 * desde "Trayectoria academica".</p>
 */
@Service
public class ImportacionEstudiantesService {

    static final int COLUMNAS = 13;

    private final EstudianteService estudianteService;
    private final TrayectoriaService trayectoriaService;
    private final ProgramaEstudioRepository programaEstudioRepository;
    private final PlanEstudioRepository planEstudioRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public ImportacionEstudiantesService(EstudianteService estudianteService, TrayectoriaService trayectoriaService,
                                          ProgramaEstudioRepository programaEstudioRepository,
                                          PlanEstudioRepository planEstudioRepository, SesionActual sesionActual,
                                          AuditoriaService auditoriaService) {
        this.estudianteService = estudianteService;
        this.trayectoriaService = trayectoriaService;
        this.programaEstudioRepository = programaEstudioRepository;
        this.planEstudioRepository = planEstudioRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public ResultadoImportacion importar(Path archivo) {
        return importar(archivo, ProgresoImportacion.NINGUNO);
    }

    public ResultadoImportacion importar(Path archivo, ProgresoImportacion progreso) {
        sesionActual.requerirAutenticacion();

        List<ErrorImportacion> errores = new ArrayList<>();
        int exitosas = 0;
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
                    procesarFila(fila);
                    exitosas++;
                } catch (SigfaException | IllegalArgumentException e) {
                    errores.add(new ErrorImportacion(numeroFila, e.getMessage()));
                }
                progreso.avance(Math.min(1.0, (double) numeroFila / ultimaFila),
                        "Fila " + numeroFila + " de " + ultimaFila + " (" + exitosas + " importadas)");
            }
        } catch (IOException e) {
            throw new SigfaException("No se pudo leer el archivo Excel.", e);
        }

        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, "IMPORTAR_ESTUDIANTES", "estudiantes", null,
                "total=" + totalFilas + ", exitosas=" + exitosas + ", errores=" + errores.size());

        return new ResultadoImportacion(totalFilas, exitosas, errores);
    }

    private void procesarFila(Row fila) {
        String codigo = LectorExcel.texto(fila, 0);
        String dni = LectorExcel.texto(fila, 1);
        String apellidoPaterno = LectorExcel.texto(fila, 2);
        String apellidoMaterno = LectorExcel.texto(fila, 3);
        String nombres = LectorExcel.texto(fila, 4);
        Sexo sexo = parsearSexo(LectorExcel.texto(fila, 5));
        LocalDate fechaNacimiento = LectorExcel.fecha(fila, 6);
        String direccion = LectorExcel.texto(fila, 7);
        String telefono = LectorExcel.texto(fila, 8);
        String correo = LectorExcel.texto(fila, 9);

        Estudiante estudiante = estudianteService.crear(codigo, dni, nombres, apellidoPaterno, apellidoMaterno,
                fechaNacimiento, sexo, direccion, telefono, correo);

        matricularSiCorresponde(fila, estudiante);
    }

    /**
     * Programa/Plan/Fecha Inicio son opcionales: si la fila no trae
     * ninguno, el estudiante queda creado sin trayectoria (igual que
     * antes de este cambio). Si trae Programa, Plan pasa a ser
     * obligatorio en esa misma fila -- no tiene sentido indicar uno sin
     * el otro.
     */
    private void matricularSiCorresponde(Row fila, Estudiante estudiante) {
        String codigoPrograma = LectorExcel.texto(fila, 10);
        String codigoPlan = LectorExcel.texto(fila, 11);
        if (codigoPrograma == null && codigoPlan == null) {
            return;
        }

        String codigoProgramaEfectivo = LectorExcel.textoObligatorio(fila, 10, "Programa");
        String codigoPlanEfectivo = LectorExcel.textoObligatorio(fila, 11, "Plan");
        LocalDate fechaInicio = LectorExcel.fecha(fila, 12);

        ProgramaEstudio programa = programaEstudioRepository.findByCodigo(codigoProgramaEfectivo)
                .orElseThrow(() -> new ValidacionException("El programa '" + codigoProgramaEfectivo + "' no existe."));
        PlanEstudio plan = planEstudioRepository.findByProgramaIdAndCodigo(programa.getId(), codigoPlanEfectivo)
                .orElseThrow(() -> new ValidacionException("El plan '" + codigoPlanEfectivo
                        + "' no existe en el programa '" + codigoProgramaEfectivo + "'."));

        trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan.getId(), fechaInicio,
                "Importado desde Excel");
    }

    private Sexo parsearSexo(String texto) {
        String normalizado = LectorExcel.normalizarMayusculas(texto);
        if (normalizado == null) {
            return null;
        }
        return switch (normalizado) {
            case "M", "MASCULINO" -> Sexo.M;
            case "F", "FEMENINO" -> Sexo.F;
            default -> throw new IllegalArgumentException("Sexo \"" + texto + "\" invalido (use M o F).");
        };
    }
}
