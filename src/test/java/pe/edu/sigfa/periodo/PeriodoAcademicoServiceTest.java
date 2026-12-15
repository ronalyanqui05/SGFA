package pe.edu.sigfa.periodo;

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
import pe.edu.sigfa.periodo.domain.EstadoPeriodoAcademico;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PeriodoAcademicoServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-periodo-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private PeriodoAcademicoService periodoAcademicoService;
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
    void crearYEditarPeriodoFunciona() {
        PeriodoAcademico periodo = periodoAcademicoService.crear(
                "2026-I", 2026, "I", LocalDate.of(2026, 3, 1), LocalDate.of(2026, 7, 15));
        assertThat(periodo.getEstado()).isEqualTo(EstadoPeriodoAcademico.ACTIVO);

        PeriodoAcademico editado = periodoAcademicoService.editar(
                periodo.getId(), "2026-I", 2026, "I", LocalDate.of(2026, 3, 5), LocalDate.of(2026, 7, 20));
        assertThat(editado.getFechaInicio()).isEqualTo(LocalDate.of(2026, 3, 5));
    }

    @Test
    void crearPeriodoConNombreDuplicadoFalla() {
        periodoAcademicoService.crear("2026-II", 2026, "II", null, null);

        assertThatThrownBy(() -> periodoAcademicoService.crear("2026-II", 2026, "II", null, null))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void cambiarEstadoACerradoFunciona() {
        PeriodoAcademico periodo = periodoAcademicoService.crear("2025-II", 2025, "II", null, null);

        PeriodoAcademico cerrado = periodoAcademicoService.cambiarEstado(periodo.getId(), EstadoPeriodoAcademico.CERRADO);

        assertThat(cerrado.getEstado()).isEqualTo(EstadoPeriodoAcademico.CERRADO);
    }

    @Test
    void crearPeriodoSinSesionAdminFalla() {
        authService.cerrarSesion();

        assertThatThrownBy(() -> periodoAcademicoService.crear("2027-I", 2027, "I", null, null))
                .isInstanceOf(AccesoDenegadoException.class);
    }
}
