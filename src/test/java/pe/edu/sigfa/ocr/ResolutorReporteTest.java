package pe.edu.sigfa.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.ocr.service.ReconocedorReporteCalificaciones.CursoDetectado;
import pe.edu.sigfa.ocr.service.ReconocedorReporteCalificaciones.ReporteDetectado;
import pe.edu.sigfa.ocr.service.ResolutorReporte;
import pe.edu.sigfa.ocr.service.ResolutorReporte.Estado;
import pe.edu.sigfa.ocr.service.ResolutorReporte.Propuesta;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.CursoService;
import pe.edu.sigfa.programa.service.PlanCursoService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ResolutorReporteTest {

    @BeforeAll
    static void baseAislada() throws IOException {
        System.setProperty("sigfa.home-dir", Files.createTempDirectory("sigfa-resolutor-test-home-").toString());
    }

    @Autowired
    private pe.edu.sigfa.institucion.service.InstitucionService institucionService;
    @Autowired
    private ResolutorReporte resolutor;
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
    private EstudianteRepository estudianteRepository;
    @Autowired
    private TrayectoriaService trayectoriaService;
    @Autowired
    private RegistroAcademicoService registroAcademicoService;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    private static AdminBootstrapResult.Credenciales credenciales;
    private static boolean catalogoCreado;
    private static Ciclo ciclo1;
    private static PlanEstudio plan;

    private static final String TEXTO_PROGRAMA = "Programa de Estudios EDUCACION ASTRONOMIA APLICADA Ciclo CICLO I";

    @BeforeEach
    void preparar() {
        if (credenciales == null) {
            credenciales = adminBootstrapResult.consumir().orElseThrow();
        }
        authService.cerrarSesion();
        authService.autenticar(credenciales.username(), credenciales.password());
        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", "Av. Principal 123", null, null);
        }
        if (!catalogoCreado) {
            ProgramaEstudio programa = programaEstudioService.crear("AST", "Educacion Astronomia Aplicada", null, 10);
            plan = planEstudioService.crear(programa.getId(), "PA-1", "Plan astronomia", null, null);
            ciclo1 = cicloService.crear(plan.getId(), 1, "Ciclo I", 1);
            var lectura = cursoService.crear("AST-I_CM01", "LECTURA Y ESCRITURA EN LA EDUCACIÓN SUPERIOR", 3, 4, null);
            var desarrollo = cursoService.crear("AST-I_CM02", "DESARROLLO PERSONAL I", 5, 6, null);
            var desarrolloDos = cursoService.crear("AST-I_CM03", "DESARROLLO PERSONAL II", 5, 6, null);
            planCursoService.asignar(plan.getId(), ciclo1.getId(), lectura.getId(), 1, true);
            planCursoService.asignar(plan.getId(), ciclo1.getId(), desarrollo.getId(), 2, true);
            planCursoService.asignar(plan.getId(), ciclo1.getId(), desarrolloDos.getId(), 3, true);
            periodoAcademicoService.crear("2031-I", 2031, null, null, null);
            catalogoCreado = true;
        }
    }

    private static ReporteDetectado reporte(String matricula, String paterno, List<CursoDetectado> cursos, Double promedio) {
        return new ReporteDetectado(matricula, paterno, "CONDORCALLO", "Eynar", "2031-I", 1, TEXTO_PROGRAMA, cursos,
                promedio, List.of());
    }

    private static List<CursoDetectado> cursosCompletos() {
        return List.of(new CursoDetectado("LECTURA Y ESCRITURA EN LA EDUCACION SUPERIOR", 16.0, "LOGRADO"),
                new CursoDetectado("DESARROLLO PERSONAL I", 14.0, "PROCESO"));
    }

    @Test
    void unReporteCompletoDeEstudianteNuevoQuedaListo() {
        Propuesta p = resolutor.proponer(reporte("70000001", "APAZA", cursosCompletos(), 14.75));

        assertThat(p.avisos()).isEmpty();
        assertThat(p.estado()).isEqualTo(Estado.LISTO);
        assertThat(p.esNuevo()).isTrue();
        assertThat(p.programa().getNombre()).isEqualTo("Educacion Astronomia Aplicada");
        assertThat(p.plan().getId()).isEqualTo(plan.getId());
        assertThat(p.ciclo().getNumero()).isEqualTo(1);
        assertThat(p.periodo().getNombre()).isEqualTo("2031-I");
        assertThat(p.cursosEmparejados()).isEqualTo(2);
        // (16 x 3 + 14 x 5) / 8 con los creditos del plan, no los del reporte
        assertThat(p.promedioCalculado()).isEqualTo(14.75);
    }

    @Test
    void unPromedioImpresoQueNoCuadraPideRevision() {
        // Una nota mal leida (18 en vez de 16) hace que el promedio calculado no coincida con el impreso.
        var cursos = List.of(new CursoDetectado("LECTURA Y ESCRITURA EN LA EDUCACION SUPERIOR", 18.0, "LOGRADO"),
                new CursoDetectado("DESARROLLO PERSONAL I", 14.0, "PROCESO"));

        Propuesta p = resolutor.proponer(reporte("70000002", "APAZA", cursos, 14.75));

        assertThat(p.estado()).isEqualTo(Estado.REVISAR);
        assertThat(p.avisos()).anyMatch(a -> a.contains("promedio impreso"));
    }

    @Test
    void unCursoQueNoSeIdentificaPideRevision() {
        var cursos = List.of(new CursoDetectado("MATERIA QUE NO EXISTE EN EL PLAN", 15.0, "LOGRADO"));

        Propuesta p = resolutor.proponer(reporte("70000003", "APAZA", cursos, null));

        assertThat(p.estado()).isEqualTo(Estado.REVISAR);
        assertThat(p.avisos()).anyMatch(a -> a.contains("no se identifico el curso"));
        assertThat(p.cursosEmparejados()).isZero();
    }

    @Test
    void unaSituacionQueContradiceLaNotaPideRevision() {
        var cursos = List.of(new CursoDetectado("LECTURA Y ESCRITURA EN LA EDUCACION SUPERIOR", 10.0, "LOGRADO"));

        Propuesta p = resolutor.proponer(reporte("70000004", "APAZA", cursos, null));

        assertThat(p.avisos()).anyMatch(a -> a.contains("corresponde a INICIO"));
    }

    @Test
    void unNivelDeDiferenciaEnElBordeNoEsContradiccion() {
        // En el reporte real un 14 viene como EN PROCESO aunque la escala del sistema lo cuente como LOGRADO.
        var cursos = List.of(new CursoDetectado("LECTURA Y ESCRITURA EN LA EDUCACION SUPERIOR", 14.0, "PROCESO"));

        Propuesta p = resolutor.proponer(reporte("70000011", "APAZA", cursos, 14.0));

        assertThat(p.avisos()).isEmpty();
        assertThat(p.estado()).isEqualTo(Estado.LISTO);
    }

    @Test
    void sinPromedioImpresoNoSePuedeVerificarYPideRevision() {
        Propuesta p = resolutor.proponer(reporte("70000012", "APAZA", cursosCompletos(), null));

        assertThat(p.estado()).isEqualTo(Estado.REVISAR);
        assertThat(p.avisos()).anyMatch(a -> a.contains("promedio impreso"));
    }

    @Test
    void unaMatriculaDeSieteDigitosPideRevisarSiSePerdioUnDigito() {
        Propuesta p = resolutor.proponer(reporte("7000013", "APAZA", cursosCompletos(), 14.75));

        assertThat(p.estado()).isEqualTo(Estado.REVISAR);
        assertThat(p.avisos()).anyMatch(a -> a.contains("7 digitos"));
    }

    @Test
    void elPeriodoIlegibleSeCompletaConElDelRestoDelLote() {
        var sinPeriodo = new ReporteDetectado("70000014", "APAZA", "X", "Eynar", null, 1, TEXTO_PROGRAMA, cursosCompletos(),
                14.75, List.of("No se reconocio el periodo academico."));

        var lote = resolutor.proponerTodos(List.of(reporte("70000015", "APAZA", cursosCompletos(), 14.75),
                reporte("70000016", "APAZA", cursosCompletos(), 14.75), sinPeriodo));

        assertThat(lote.get(2).periodo().getNombre()).isEqualTo("2031-I");
        assertThat(lote.get(2).estado()).isEqualTo(Estado.LISTO);
        assertThat(lote.get(2).notas()).anyMatch(n -> n.contains("resto del lote"));
    }

    @Test
    void elCicloIlegibleSeDeduceDeLosCursos() {
        var sinCiclo = new ReporteDetectado("70000017", "APAZA", "X", "Eynar", "2031-I", null, TEXTO_PROGRAMA,
                cursosCompletos(), 14.75, List.of("No se reconocio el ciclo."));

        Propuesta p = resolutor.proponer(sinCiclo);

        assertThat(p.ciclo().getNumero()).isEqualTo(1);
        assertThat(p.estado()).isEqualTo(Estado.LISTO);
        assertThat(p.notas()).anyMatch(n -> n.contains("se dedujo de los cursos"));
    }

    @Test
    void sinPeriodoOSinProgramaNoEsLista() {
        var sinDatos = new ReporteDetectado("70000005", "APAZA", "X", "Eynar", "1900-I", 1, "texto sin programa",
                cursosCompletos(), null, List.of());

        Propuesta p = resolutor.proponer(sinDatos);

        assertThat(p.estado()).isEqualTo(Estado.REVISAR);
        assertThat(p.avisos()).anyMatch(a -> a.contains("programa")).anyMatch(a -> a.contains("1900-I"));
    }

    @Test
    void guardarRegistraAlEstudianteNuevoYLuegoSoloAgregaNotasAlExistente() {
        Propuesta nueva = resolutor.proponer(reporte("70000006", "APAZA", cursosCompletos(), 14.75));
        var resultado = resolutor.guardar(nueva);

        assertThat(resultado.estudianteNuevo()).isTrue();
        assertThat(resultado.notasGuardadas()).isEqualTo(2);
        assertThat(resultado.promedioCalculado()).isEqualTo(14.75);
        assertThat(estudianteRepository.findByDni("70000006")).isPresent();
        var trayectorias = trayectoriaService.listarPorEstudiante(resultado.estudiante().getId());
        assertThat(trayectorias).hasSize(1);

        // Segundo reporte del mismo estudiante (mismo periodo, otro curso): no se duplica nada.
        var otroCurso = List.of(new CursoDetectado("DESARROLLO PERSONAL II", 17.0, "LOGRADO"));
        Propuesta existente = resolutor.proponer(reporte("70000006", "APAZA", otroCurso, null));
        assertThat(existente.esNuevo()).isFalse();
        assertThat(existente.plan().getId()).isEqualTo(plan.getId());

        var segundo = resolutor.guardar(existente);

        assertThat(segundo.estudianteNuevo()).isFalse();
        assertThat(trayectoriaService.listarPorEstudiante(resultado.estudiante().getId())).hasSize(1);
        assertThat(estudianteRepository.findAll().stream().filter(e -> "70000006".equals(e.getDni()))).hasSize(1);
        var filas = registroAcademicoService.listarVigentesPorCiclo(trayectorias.get(0).getId(), ciclo1.getId());
        assertThat(filas).filteredOn(f -> f.registro() != null).hasSize(3);
    }

    @Test
    void siLaMatriculaEsDeOtraPersonaSeAvisa() {
        resolutor.guardar(resolutor.proponer(reporte("70000007", "QUISPE", cursosCompletos(), null)));

        // El OCR leyo mal la matricula: cae en 70000007 pero el apellido es otro.
        Propuesta p = resolutor.proponer(reporte("70000007", "MAMANI", cursosCompletos(), null));

        assertThat(p.estado()).isEqualTo(Estado.REVISAR);
        assertThat(p.avisos()).anyMatch(a -> a.contains("revise la matricula"));
    }

    @Test
    void dosHojasDelLoteConElMismoEstudianteCicloYPeriodoSeMarcan() {
        var lote = resolutor.proponerTodos(List.of(
                reporte("70000008", "APAZA", cursosCompletos(), null),
                reporte("70000008", "APAZA", cursosCompletos(), null),
                reporte("70000009", "APAZA", cursosCompletos(), 14.75)));

        assertThat(lote.get(0).avisos()).anyMatch(a -> a.contains("Otra hoja del lote"));
        assertThat(lote.get(1).avisos()).anyMatch(a -> a.contains("Otra hoja del lote"));
        assertThat(lote.get(2).estado()).isEqualTo(Estado.LISTO);
    }

    @Test
    void noSeGuardaSinLosDatosImprescindibles() {
        var sinPeriodo = new ReporteDetectado("70000010", "APAZA", "X", "Eynar", null, 1, TEXTO_PROGRAMA,
                cursosCompletos(), null, List.of());

        assertThatThrownBy(() -> resolutor.guardar(resolutor.proponer(sinPeriodo)))
                .isInstanceOf(ValidacionException.class);
    }
}
