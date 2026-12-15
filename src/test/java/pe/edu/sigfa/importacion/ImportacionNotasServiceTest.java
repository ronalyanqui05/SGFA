package pe.edu.sigfa.importacion;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.importacion.service.ImportacionNotasService;
import pe.edu.sigfa.importacion.service.ResultadoImportacion;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.nota.domain.RegistroAcademico;
import pe.edu.sigfa.nota.repository.RegistroAcademicoRepository;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.CursoService;
import pe.edu.sigfa.programa.service.PlanCursoService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ImportacionNotasServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-importacion-notas-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private InstitucionService institucionService;
    @Autowired
    private ProgramaEstudioService programaEstudioService;
    @Autowired
    private PlanEstudioService planEstudioService;
    @Autowired
    private CicloService cicloService;
    @Autowired
    private CursoService cursoService;
    @Autowired
    private PlanCursoService planCursoService;
    @Autowired
    private PeriodoAcademicoService periodoAcademicoService;
    @Autowired
    private EstudianteService estudianteService;
    @Autowired
    private EstudianteRepository estudianteRepository;
    @Autowired
    private TrayectoriaService trayectoriaService;
    @Autowired
    private RegistroAcademicoRepository registroAcademicoRepository;
    @Autowired
    private ImportacionNotasService importacionNotasService;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;

    private ProgramaEstudio programa;
    private PlanEstudio plan;
    private Ciclo ciclo1;
    private Curso curso1;
    private PlanCurso planCurso1;
    private PeriodoAcademico periodo;
    private Estudiante estudianteExistente;
    private Trayectoria trayectoriaExistente;

    @BeforeEach
    void prepararDatosBase() {
        if (credencialesAdmin == null) {
            credencialesAdmin = adminBootstrapResult.consumir()
                    .orElseThrow(() -> new IllegalStateException("El admin inicial no se genero"));
        }
        authService.cerrarSesion();
        authService.autenticar(credencialesAdmin.username(), credencialesAdmin.password());

        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", "Av. Principal 123", null, null);
        }

        long marca = System.nanoTime();
        programa = programaEstudioService.crear("PROG" + marca, "Programa import", null, 10);
        plan = planEstudioService.crear(programa.getId(), "PLAN" + marca, "Plan import", null, null);
        ciclo1 = cicloService.crear(plan.getId(), 1, "Primer ciclo", 1);
        curso1 = cursoService.crear("CUR" + marca, "Curso importado", 4, null, null);
        planCurso1 = planCursoService.asignar(plan.getId(), ciclo1.getId(), curso1.getId(), 1, true);
        periodo = periodoAcademicoService.crear("PER" + marca, 2026, "I", null, null);

        estudianteExistente = estudianteService.crear("EXIST" + marca, null, "Maria", "Condori", null, null, null,
                null, null, null);
        trayectoriaExistente = trayectoriaService.iniciar(estudianteExistente.getId(), programa.getId(), plan.getId(),
                null, null);
    }

    @Test
    void importaNotasDeExistenteYCreaEstudianteConTrayectoriaParaHistoricoCompleto() throws IOException {
        long marca = System.nanoTime();
        String codigoNuevo = "NUEVO" + marca;
        String cursoInexistente = "NOEXISTE" + marca;

        String[] cabecera = {"Codigo Estudiante", "DNI", "Apellido Paterno", "Apellido Materno", "Nombres",
                "Programa", "Plan", "Fecha Inicio Trayectoria", "Ciclo", "Curso", "Periodo", "Nota", "Situacion",
                "Observacion"};
        Object[][] filas = {
                // notas de un estudiante ya matriculado: Programa/Plan en blanco, usa su trayectoria activa.
                {estudianteExistente.getCodigo(), null, null, null, null, null, null, null, "1", curso1.getCodigo(),
                        periodo.getNombre(), "16", "APROBADO", null},
                // historico completo: estudiante nuevo, se crea junto con su trayectoria, con fecha de inicio
                // propia en vez de la fecha de hoy (importacion de datos historicos).
                {codigoNuevo, null, "Torres", "Apaza", "Luis", programa.getCodigo(), plan.getCodigo(), "2024-03-01",
                        "1", curso1.getCodigo(), periodo.getNombre(), "14", "APROBADO", "importado"},
                // curso inexistente: debe quedar como error, no debe abortar las demas filas.
                {estudianteExistente.getCodigo(), null, null, null, null, null, null, null, "1", cursoInexistente,
                        periodo.getNombre(), "10", "APROBADO", null},
                // nota fuera de rango: tambien debe quedar como error individual.
                {estudianteExistente.getCodigo(), null, null, null, null, null, null, null, "1", curso1.getCodigo(),
                        periodo.getNombre(), "25", "APROBADO", null},
        };
        Path archivo = escribirWorkbook(cabecera, filas);

        ResultadoImportacion resultado = importacionNotasService.importar(archivo);

        assertThat(resultado.totalFilas()).isEqualTo(4);
        assertThat(resultado.exitosas()).isEqualTo(2);
        assertThat(resultado.errores()).hasSize(2);
        assertThat(resultado.errores()).anySatisfy(e -> assertThat(e.mensaje()).contains(cursoInexistente));
        assertThat(resultado.errores()).anySatisfy(e -> assertThat(e.mensaje()).contains("entre 0 y 20"));

        RegistroAcademico registroExistente = registroAcademicoRepository
                .findByTrayectoriaIdAndPlanCursoIdAndPeriodoId(trayectoriaExistente.getId(), planCurso1.getId(),
                        periodo.getId())
                .orElseThrow();
        assertThat(registroExistente.getNotaFinal()).isEqualTo(16.0);

        Estudiante nuevo = estudianteRepository.findByCodigo(codigoNuevo).orElseThrow();
        Trayectoria trayectoriaNueva = trayectoriaService.obtenerActiva(nuevo.getId()).orElseThrow();
        assertThat(trayectoriaNueva.getFechaInicio()).isEqualTo(java.time.LocalDate.of(2024, 3, 1));
        RegistroAcademico registroNuevo = registroAcademicoRepository
                .findByTrayectoriaIdAndPlanCursoIdAndPeriodoId(trayectoriaNueva.getId(), planCurso1.getId(),
                        periodo.getId())
                .orElseThrow();
        assertThat(registroNuevo.getNotaFinal()).isEqualTo(14.0);
        assertThat(registroNuevo.getObservacion()).isEqualTo("importado");
    }

    @Test
    void mismoEstudianteConOtroCicloSoloAgregaNotaSinDuplicarNadaEnLaMismaTrayectoria() throws IOException {
        // El estudiante ya tiene trayectoria activa en Ciclo 1. Se agrega
        // un segundo ciclo al MISMO plan y se importa una fila para ese
        // mismo estudiante (Programa/Plan en blanco) pero con Ciclo 2 --
        // no debe crear otro estudiante ni otra trayectoria, solo una nota
        // mas contra la trayectoria que ya tenia.
        Ciclo ciclo2 = cicloService.crear(plan.getId(), 2, "Segundo ciclo", 2);
        Curso curso2 = cursoService.crear("CUR2" + System.nanoTime(), "Curso del ciclo 2", 3, null, null);
        PlanCurso planCurso2 = planCursoService.asignar(plan.getId(), ciclo2.getId(), curso2.getId(), 1, true);

        String[] cabecera = {"Codigo Estudiante", "DNI", "Apellido Paterno", "Apellido Materno", "Nombres",
                "Programa", "Plan", "Fecha Inicio Trayectoria", "Ciclo", "Curso", "Periodo", "Nota", "Situacion",
                "Observacion"};
        Object[][] filas = {
                {estudianteExistente.getCodigo(), null, null, null, null, null, null, null, "2", curso2.getCodigo(),
                        periodo.getNombre(), "17", "APROBADO", null},
        };
        Path archivo = escribirWorkbook(cabecera, filas);

        ResultadoImportacion resultado = importacionNotasService.importar(archivo);

        assertThat(resultado.exitosas()).isEqualTo(1);
        assertThat(resultado.errores()).isEmpty();

        // Sigue siendo el MISMO estudiante y la MISMA trayectoria de antes.
        assertThat(estudianteRepository.findByCodigo(estudianteExistente.getCodigo()).orElseThrow().getId())
                .isEqualTo(estudianteExistente.getId());
        Trayectoria trayectoriaTrasImportar = trayectoriaService.obtenerActiva(estudianteExistente.getId()).orElseThrow();
        assertThat(trayectoriaTrasImportar.getId()).isEqualTo(trayectoriaExistente.getId());

        RegistroAcademico notaCiclo2 = registroAcademicoRepository
                .findByTrayectoriaIdAndPlanCursoIdAndPeriodoId(trayectoriaExistente.getId(), planCurso2.getId(),
                        periodo.getId())
                .orElseThrow();
        assertThat(notaCiclo2.getNotaFinal()).isEqualTo(17.0);
    }

    @Test
    void trayectoriaActivaEnOtroPlanQuedaComoError() throws IOException {
        long marca = System.nanoTime();
        ProgramaEstudio otroPrograma = programaEstudioService.crear("PROG2" + marca, "Otro programa", null, 10);
        PlanEstudio otroPlan = planEstudioService.crear(otroPrograma.getId(), "PLAN2" + marca, "Otro plan", null, null);

        String[] cabecera = {"Codigo Estudiante", "DNI", "Apellido Paterno", "Apellido Materno", "Nombres",
                "Programa", "Plan", "Fecha Inicio Trayectoria", "Ciclo", "Curso", "Periodo", "Nota", "Situacion",
                "Observacion"};
        Object[][] filas = {
                {estudianteExistente.getCodigo(), null, null, null, null, otroPrograma.getCodigo(),
                        otroPlan.getCodigo(), null, "1", curso1.getCodigo(), periodo.getNombre(), "10", "APROBADO",
                        null},
        };
        Path archivo = escribirWorkbook(cabecera, filas);

        ResultadoImportacion resultado = importacionNotasService.importar(archivo);

        assertThat(resultado.exitosas()).isZero();
        assertThat(resultado.errores()).hasSize(1);
        assertThat(resultado.errores().get(0).mensaje()).contains("ya tiene una trayectoria activa");
    }

    private Path escribirWorkbook(String[] cabecera, Object[][] filas) throws IOException {
        Path archivo = Files.createTempFile("sigfa-import-notas-", ".xlsx");
        try (XSSFWorkbook libro = new XSSFWorkbook()) {
            Sheet hoja = libro.createSheet("Notas");
            Row filaCabecera = hoja.createRow(0);
            for (int i = 0; i < cabecera.length; i++) {
                filaCabecera.createCell(i).setCellValue(cabecera[i]);
            }
            for (int f = 0; f < filas.length; f++) {
                Row fila = hoja.createRow(f + 1);
                Object[] datos = filas[f];
                for (int c = 0; c < datos.length; c++) {
                    if (datos[c] != null) {
                        fila.createCell(c).setCellValue(datos[c].toString());
                    }
                }
            }
            try (OutputStream salida = Files.newOutputStream(archivo)) {
                libro.write(salida);
            }
        }
        return archivo;
    }
}
