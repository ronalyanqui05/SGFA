package pe.edu.sigfa.dashboard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.common.exception.AccesoDenegadoException;
import pe.edu.sigfa.dashboard.service.DashboardService;
import pe.edu.sigfa.dashboard.service.ResumenDashboard;
import pe.edu.sigfa.estudiante.domain.EstadoEstudiante;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DashboardServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-dashboard-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private InstitucionService institucionService;
    @Autowired
    private ProgramaEstudioService programaEstudioService;
    @Autowired
    private PlanEstudioService planEstudioService;
    @Autowired
    private PeriodoAcademicoService periodoAcademicoService;
    @Autowired
    private EstudianteService estudianteService;
    @Autowired
    private DashboardService dashboardService;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;

    @BeforeEach
    void loginComoAdmin() {
        if (credencialesAdmin == null) {
            credencialesAdmin = adminBootstrapResult.consumir()
                    .orElseThrow(() -> new IllegalStateException("El admin inicial no se genero"));
        }
        authService.cerrarSesion();
        authService.autenticar(credencialesAdmin.username(), credencialesAdmin.password());
    }

    @Test
    void resumenCuentaEstudiantesProgramasPlanesYPeriodoActivo() {
        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", null, null, null);
        }
        var programa = programaEstudioService.crear("DAS" + System.nanoTime(), "Programa dashboard", null, 6);
        planEstudioService.crear(programa.getId(), "PD" + System.nanoTime(), "Plan dashboard", null, null);
        periodoAcademicoService.crear("DASH" + System.nanoTime(), 2026, "I", null, null);

        estudianteService.crear(null, null, "Ana", "Vega" + System.nanoTime(),
                null, null, null, null, null, null);
        Estudiante inactivo = estudianteService.crear(null, null, "Luis", "Mamani" + System.nanoTime(),
                null, null, null, null, null, null);
        estudianteService.cambiarEstado(inactivo.getId(), EstadoEstudiante.INACTIVO);

        ResumenDashboard resumenAntes = dashboardService.obtenerResumen();

        assertThat(resumenAntes.totalEstudiantes()).isGreaterThanOrEqualTo(2);
        assertThat(resumenAntes.estudiantesActivos()).isGreaterThanOrEqualTo(1);
        assertThat(resumenAntes.totalProgramas()).isGreaterThanOrEqualTo(1);
        assertThat(resumenAntes.totalPlanes()).isGreaterThanOrEqualTo(1);
        assertThat(resumenAntes.periodoActualNombre()).isNotNull();
    }

    @Test
    void obtenerResumenSinSesionFalla() {
        authService.cerrarSesion();

        assertThatThrownBy(() -> dashboardService.obtenerResumen())
                .isInstanceOf(AccesoDenegadoException.class);
    }
}
