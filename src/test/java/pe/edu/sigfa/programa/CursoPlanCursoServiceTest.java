package pe.edu.sigfa.programa;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.institucion.service.InstitucionService;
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
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CursoPlanCursoServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-curso-test-home-");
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
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;

    @BeforeEach
    void loginComoAdminYConfigurarInstitucion() {
        if (credencialesAdmin == null) {
            credencialesAdmin = adminBootstrapResult.consumir()
                    .orElseThrow(() -> new IllegalStateException("El admin inicial no se genero"));
        }
        authService.cerrarSesion();
        authService.autenticar(credencialesAdmin.username(), credencialesAdmin.password());

        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", null, null, null);
        }
    }

    @Test
    void crearCursoYEditarloFunciona() {
        Curso curso = cursoService.crear("MAT101", "Matematica Basica", 4, 64, "OBLIGATORIO");
        assertThat(curso.getId()).isNotNull();

        Curso editado = cursoService.editar(curso.getId(), "MAT101", "Matematica Basica I", 5, 80, "OBLIGATORIO");
        assertThat(editado.getCreditos()).isEqualTo(5);
    }

    @Test
    void crearCursoConCodigoDuplicadoFalla() {
        cursoService.crear("DUP1", "Curso uno", 3, null, null);

        assertThatThrownBy(() -> cursoService.crear("DUP1", "Curso dos", 3, null, null))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void asignarCursoAUnCicloDeOtroPlanFalla() {
        ProgramaEstudio programa = programaEstudioService.crear("ASG", "Programa asignacion", null, 6);
        PlanEstudio planA = planEstudioService.crear(programa.getId(), "PA", "Plan A", null, null);
        PlanEstudio planB = planEstudioService.crear(programa.getId(), "PB", "Plan B", null, null);
        Ciclo cicloDePlanA = cicloService.crear(planA.getId(), 1, "Ciclo 1", 1);
        Curso curso = cursoService.crear("ASG101", "Curso asignacion", 3, null, null);

        assertThatThrownBy(() -> planCursoService.asignar(planB.getId(), cicloDePlanA.getId(), curso.getId(), 1, true))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void asignarYQuitarCursoDeUnCicloFunciona() {
        ProgramaEstudio programa = programaEstudioService.crear("QUI", "Programa quitar", null, 6);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "PQ", "Plan quitar", null, null);
        Ciclo ciclo = cicloService.crear(plan.getId(), 1, "Ciclo 1", 1);
        Curso curso = cursoService.crear("QUI101", "Curso quitar", 3, null, null);

        PlanCurso asignacion = planCursoService.asignar(plan.getId(), ciclo.getId(), curso.getId(), 1, true);
        assertThat(planCursoService.listarPorCiclo(ciclo.getId())).hasSize(1);

        planCursoService.quitar(asignacion.getId());
        assertThat(planCursoService.listarPorCiclo(ciclo.getId())).isEmpty();
    }

    @Test
    void quitarCursoConNotasRegistradasFalla() {
        ProgramaEstudio programa = programaEstudioService.crear("BLQ", "Programa bloqueo", null, 6);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "PB2", "Plan bloqueo", null, null);
        Ciclo ciclo = cicloService.crear(plan.getId(), 1, "Ciclo 1", 1);
        Curso curso = cursoService.crear("BLQ101", "Curso bloqueo", 3, null, null);
        PlanCurso asignacion = planCursoService.asignar(plan.getId(), ciclo.getId(), curso.getId(), 1, true);
        PeriodoAcademico periodo = periodoAcademicoService.crear("2026-I", 2026, "I", null, null);

        // Estudiante y trayectoria todavia no tienen entidad/servicio propio
        // (llegan en las Fases 6/7): se insertan directo por SQL solo para
        // simular que ya existe una nota que depende de esta asignacion.
        jdbcTemplate.update(
                "INSERT INTO estudiantes (nombres, apellido_paterno, estado) VALUES (?, ?, 'ACTIVO')",
                "Juan", "Perez");
        Long estudianteId = jdbcTemplate.queryForObject("SELECT last_insert_rowid()", Long.class);

        jdbcTemplate.update(
                "INSERT INTO trayectorias_academicas (estudiante_id, programa_id, plan_estudio_id, estado) "
                        + "VALUES (?, ?, ?, 'ACTIVA')",
                estudianteId, programa.getId(), plan.getId());
        Long trayectoriaId = jdbcTemplate.queryForObject("SELECT last_insert_rowid()", Long.class);

        Long situacionId = jdbcTemplate.queryForObject(
                "SELECT id FROM situaciones_academicas WHERE codigo = 'APROBADO'", Long.class);

        jdbcTemplate.update(
                "INSERT INTO registros_academicos (trayectoria_id, plan_curso_id, periodo_id, nota_final, situacion_id) "
                        + "VALUES (?, ?, ?, 17, ?)",
                trayectoriaId, asignacion.getId(), periodo.getId(), situacionId);

        assertThatThrownBy(() -> planCursoService.quitar(asignacion.getId()))
                .isInstanceOf(ValidacionException.class);
    }
}
