package pe.edu.sigfa.trayectoria;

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
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.nota.repository.RegistroAcademicoRepository;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.CursoService;
import pe.edu.sigfa.programa.service.PlanCursoService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.trayectoria.domain.EstadoTrayectoria;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class TrayectoriaServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-trayectoria-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private InstitucionService institucionService;
    @Autowired
    private ProgramaEstudioService programaEstudioService;
    @Autowired
    private PlanEstudioService planEstudioService;
    @Autowired
    private EstudianteService estudianteService;
    @Autowired
    private TrayectoriaService trayectoriaService;
    @Autowired
    private CicloService cicloService;
    @Autowired
    private CursoService cursoService;
    @Autowired
    private PlanCursoService planCursoService;
    @Autowired
    private PeriodoAcademicoService periodoAcademicoService;
    @Autowired
    private RegistroAcademicoService registroAcademicoService;
    @Autowired
    private RegistroAcademicoRepository registroAcademicoRepository;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;
    private ProgramaEstudio programa;
    private PlanEstudio plan2020;
    private PlanEstudio plan2024;

    @BeforeEach
    void prepararDatosBase() {
        if (credencialesAdmin == null) {
            credencialesAdmin = adminBootstrapResult.consumir()
                    .orElseThrow(() -> new IllegalStateException("El admin inicial no se genero"));
        }
        authService.cerrarSesion();
        authService.autenticar(credencialesAdmin.username(), credencialesAdmin.password());

        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", null, null, null);
        }
        programa = programaEstudioService.crear("COM" + System.nanoTime(), "Comunicacion", null, 10);
        plan2020 = planEstudioService.crear(programa.getId(), "PLAN2020", "Plan 2020", null, null);
        plan2024 = planEstudioService.crear(programa.getId(), "PLAN2024", "Plan 2024", null, null);
    }

    private Estudiante crearEstudiante() {
        return estudianteService.crear(null, null, "Juan", "Perez" + System.nanoTime(), null, null, null, null, null, null);
    }

    @Test
    void iniciarTrayectoriaFunciona() {
        Estudiante estudiante = crearEstudiante();

        Trayectoria trayectoria = trayectoriaService.iniciar(
                estudiante.getId(), programa.getId(), plan2020.getId(), null, "Ingreso regular");

        assertThat(trayectoria.getEstado()).isEqualTo(EstadoTrayectoria.ACTIVA);
        assertThat(trayectoriaService.obtenerActiva(estudiante.getId())).isPresent();
    }

    @Test
    void iniciarSegundaTrayectoriaSinCerrarLaActivaFalla() {
        Estudiante estudiante = crearEstudiante();
        trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan2020.getId(), null, null);

        assertThatThrownBy(() -> trayectoriaService.iniciar(
                estudiante.getId(), programa.getId(), plan2024.getId(), null, null))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void cambiarPlanCierraLaAnteriorYCreaUnaNuevaSinPerderHistorial() {
        Estudiante estudiante = crearEstudiante();
        Trayectoria original = trayectoriaService.iniciar(
                estudiante.getId(), programa.getId(), plan2020.getId(), null, null);

        Trayectoria nueva = trayectoriaService.cambiarPlan(
                estudiante.getId(), programa.getId(), plan2024.getId(), null, "Cambio de plan de estudios");

        assertThat(nueva.getEstado()).isEqualTo(EstadoTrayectoria.ACTIVA);
        assertThat(nueva.getPlanEstudio().getId()).isEqualTo(plan2024.getId());

        verificarHistorialConservado(estudiante, original, nueva);
    }

    private void verificarHistorialConservado(Estudiante estudiante, Trayectoria original, Trayectoria nueva) {
        List<Trayectoria> historial = trayectoriaService.listarPorEstudiante(estudiante.getId());
        assertThat(historial).hasSize(2);
        assertThat(historial).anySatisfy(t -> {
            assertThat(t.getId()).isEqualTo(original.getId());
            assertThat(t.getEstado()).isEqualTo(EstadoTrayectoria.TRASLADADA);
        });
        assertThat(historial).anySatisfy(t -> assertThat(t.getId()).isEqualTo(nueva.getId()));
    }

    @Test
    void cambiarPlanSinTrayectoriaActivaFalla() {
        Estudiante estudiante = crearEstudiante();

        assertThatThrownBy(() -> trayectoriaService.cambiarPlan(
                estudiante.getId(), programa.getId(), plan2024.getId(), null, null))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void finalizarYRetirarFuncionan() {
        Estudiante estudiante1 = crearEstudiante();
        Trayectoria t1 = trayectoriaService.iniciar(estudiante1.getId(), programa.getId(), plan2020.getId(), null, null);
        trayectoriaService.finalizar(t1.getId(), null, "Egreso");
        assertThat(trayectoriaService.obtenerActiva(estudiante1.getId())).isEmpty();

        Estudiante estudiante2 = crearEstudiante();
        Trayectoria t2 = trayectoriaService.iniciar(estudiante2.getId(), programa.getId(), plan2020.getId(), null, null);
        trayectoriaService.retirar(t2.getId(), null, "Retiro voluntario");
        assertThat(trayectoriaService.obtenerActiva(estudiante2.getId())).isEmpty();
    }

    @Test
    void planDeOtroProgramaFalla() {
        Estudiante estudiante = crearEstudiante();
        ProgramaEstudio otroPrograma = programaEstudioService.crear("OTR" + System.nanoTime(), "Otro programa", null, 8);

        assertThatThrownBy(() -> trayectoriaService.iniciar(
                estudiante.getId(), otroPrograma.getId(), plan2020.getId(), null, null))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void editarCorrigeProgramaYPlanAunqueEsteRetiradaYTengaNotas() {
        Estudiante estudiante = crearEstudiante();
        Trayectoria trayectoria = trayectoriaService.iniciar(
                estudiante.getId(), programa.getId(), plan2020.getId(), null, "Plan equivocado");
        registrarUnaNota(trayectoria, plan2020);
        trayectoriaService.retirar(trayectoria.getId(), null, "Retiro por error");

        Trayectoria corregida = trayectoriaService.editar(
                trayectoria.getId(), programa.getId(), plan2024.getId(), null, "Corregido: era plan2024");

        assertThat(corregida.getPlanEstudio().getId()).isEqualTo(plan2024.getId());
        assertThat(corregida.getEstado()).isEqualTo(EstadoTrayectoria.RETIRADA);
        assertThat(corregida.getObservacion()).isEqualTo("Corregido: era plan2024");
    }

    @Test
    void reactivarVuelveAActivaYLimpiaFechaFin() {
        Estudiante estudiante = crearEstudiante();
        Trayectoria trayectoria = trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan2020.getId(), null, null);
        trayectoriaService.retirar(trayectoria.getId(), null, "Me equivoque al retirar");

        Trayectoria reactivada = trayectoriaService.reactivar(trayectoria.getId());

        assertThat(reactivada.getEstado()).isEqualTo(EstadoTrayectoria.ACTIVA);
        assertThat(reactivada.getFechaFin()).isNull();
        assertThat(trayectoriaService.obtenerActiva(estudiante.getId())).isPresent();
    }

    @Test
    void reactivarFallaSiYaHayOtraTrayectoriaActiva() {
        Estudiante estudiante = crearEstudiante();
        Trayectoria primera = trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan2020.getId(), null, null);
        trayectoriaService.retirar(primera.getId(), null, null);
        trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan2024.getId(), null, null);

        assertThatThrownBy(() -> trayectoriaService.reactivar(primera.getId()))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void eliminarBorraLaTrayectoriaYSusNotasSinDejarHuerfanas() {
        Estudiante estudiante = crearEstudiante();
        Trayectoria trayectoria = trayectoriaService.iniciar(
                estudiante.getId(), programa.getId(), plan2020.getId(), null, "Trayectoria mal creada");
        registrarUnaNota(trayectoria, plan2020);

        trayectoriaService.eliminar(trayectoria.getId());

        assertThat(trayectoriaService.listarPorEstudiante(estudiante.getId())).isEmpty();
        assertThat(registroAcademicoRepository.existsByTrayectoriaId(trayectoria.getId())).isFalse();
    }

    private void registrarUnaNota(Trayectoria trayectoria, PlanEstudio plan) {
        Ciclo ciclo = cicloService.crear(plan.getId(), 1 + (int) (System.nanoTime() % 1000), "Ciclo nota", 1);
        Curso curso = cursoService.crear("TRY" + System.nanoTime(), "Curso para nota", 3, null, null);
        var planCurso = planCursoService.asignar(plan.getId(), ciclo.getId(), curso.getId(), 1, true);
        PeriodoAcademico periodo = periodoAcademicoService.crear("TRYP" + System.nanoTime(), 2026, "I", null, null);
        Long aprobadoId = registroAcademicoService.listarSituaciones().stream()
                .filter(s -> s.getCodigo().equals("APROBADO")).findFirst().orElseThrow().getId();
        registroAcademicoService.guardarMasivo(trayectoria.getId(), periodo.getId(),
                List.of(new ItemNota(planCurso.getId(), 15.0, aprobadoId, null)));
    }
}
