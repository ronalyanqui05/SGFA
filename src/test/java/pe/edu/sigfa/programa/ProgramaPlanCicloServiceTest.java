package pe.edu.sigfa.programa;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.common.exception.AccesoDenegadoException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.domain.EstadoPlanEstudio;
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
class ProgramaPlanCicloServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-programa-test-home-");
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
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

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
    void crearJerarquiaCompletaProgramaPlanCiclo() {
        ProgramaEstudio programa = programaEstudioService.crear(
                "COM", "Educacion Secundaria - Comunicacion", "Programa de formacion docente", 10);
        assertThat(programa.getId()).isNotNull();
        assertThat(programa.getInstitucion()).isNotNull();

        PlanEstudio plan = planEstudioService.crear(
                programa.getId(), "PLAN2024", "Plan 2024", LocalDate.of(2024, 3, 1), null);
        assertThat(plan.getPrograma().getId()).isEqualTo(programa.getId());

        Ciclo ciclo1 = cicloService.crear(plan.getId(), 1, "Primer ciclo", 1);
        Ciclo ciclo2 = cicloService.crear(plan.getId(), 2, "Segundo ciclo", 2);

        assertThat(cicloService.listarPorPlan(plan.getId())).extracting(Ciclo::getNumero)
                .containsExactly(ciclo1.getNumero(), ciclo2.getNumero());
    }

    @Test
    void crearProgramaConCodigoDuplicadoFalla() {
        programaEstudioService.crear("DUP", "Programa uno", null, 8);

        assertThatThrownBy(() -> programaEstudioService.crear("DUP", "Programa dos", null, 8))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void crearCicloConNumeroDuplicadoEnElMismoPlanFalla() {
        ProgramaEstudio programa = programaEstudioService.crear("CIC", "Programa ciclos", null, 6);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "P1", "Plan uno", null, null);
        cicloService.crear(plan.getId(), 1, "Primer ciclo", 1);

        assertThatThrownBy(() -> cicloService.crear(plan.getId(), 1, "Otro primer ciclo", 2))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void crearProgramaSinSesionAdminFalla() {
        authService.cerrarSesion();

        assertThatThrownBy(() -> programaEstudioService.crear("X", "Programa X", null, 6))
                .isInstanceOf(AccesoDenegadoException.class);
    }

    @Test
    void planConFechaFinAnteriorAFechaInicioFalla() {
        ProgramaEstudio programa = programaEstudioService.crear("FEC", "Programa fechas", null, 6);

        assertThatThrownBy(() -> planEstudioService.crear(programa.getId(), "PF", "Plan fechas",
                LocalDate.of(2024, 6, 1), LocalDate.of(2024, 1, 1)))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void eliminarCicloSinCursosAsignadosFunciona() {
        ProgramaEstudio programa = programaEstudioService.crear("ELC", "Programa eliminar ciclo", null, 6);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "PELC", "Plan eliminar ciclo", null, null);
        Ciclo ciclo = cicloService.crear(plan.getId(), 1, "Ciclo a eliminar", 1);

        cicloService.eliminar(ciclo.getId());

        assertThat(cicloService.listarPorPlan(plan.getId())).isEmpty();
    }

    @Test
    void eliminarPlanSinCiclosNiTrayectoriasFunciona() {
        ProgramaEstudio programa = programaEstudioService.crear("ELP", "Programa eliminar plan", null, 6);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "PELP", "Plan a eliminar", null, null);

        planEstudioService.eliminar(plan.getId());

        assertThat(planEstudioService.listarPorPrograma(programa.getId())).isEmpty();
    }

    @Test
    void eliminarPlanConCiclosFalla() {
        ProgramaEstudio programa = programaEstudioService.crear("ELPC", "Programa plan con ciclos", null, 6);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "PELPC", "Plan con ciclos", null, null);
        cicloService.crear(plan.getId(), 1, "Ciclo bloqueante", 1);

        assertThatThrownBy(() -> planEstudioService.eliminar(plan.getId()))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void eliminarCicloConCursosAsignadosFalla() {
        ProgramaEstudio programa = programaEstudioService.crear("ELCC", "Programa ciclo con cursos", null, 6);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "PELCC", "Plan ciclo con cursos", null, null);
        Ciclo ciclo = cicloService.crear(plan.getId(), 1, "Ciclo bloqueante", 1);
        Curso curso = cursoService.crear("CELCC", "Curso bloqueante", 3, null, null);
        planCursoService.asignar(plan.getId(), ciclo.getId(), curso.getId(), 1, true);

        assertThatThrownBy(() -> cicloService.eliminar(ciclo.getId()))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void reabrirUnPlanCerradoLoDejaActivo() {
        ProgramaEstudio programa = programaEstudioService.crear("REAB", "Programa reabrir plan", null, 6);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "PREAB", "Plan a reabrir", null, null);
        planEstudioService.cambiarEstado(plan.getId(), EstadoPlanEstudio.CERRADO);

        PlanEstudio reabierto = planEstudioService.cambiarEstado(plan.getId(), EstadoPlanEstudio.ACTIVO);

        assertThat(reabierto.getEstado()).isEqualTo(EstadoPlanEstudio.ACTIVO);
    }
}
