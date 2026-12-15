package pe.edu.sigfa.usuario;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;
import pe.edu.sigfa.usuario.service.CredencialesInvalidasException;
import pe.edu.sigfa.usuario.service.SesionActual;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifica el flujo de login/logout contra el administrador inicial que
 * {@code AdminInicializador} crea automaticamente en una base de datos
 * nueva (sin contrasena hardcodeada: se lee de AdminBootstrapResult, la
 * misma via que usaria la UI para mostrarla una sola vez).
 *
 * @DirtiesContext fuerza un ApplicationContext propio (con su propio
 * AdminInicializador ejecutandose una vez) en lugar de compartir el
 * contexto cacheado de otra clase de test con la misma configuracion.
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AuthServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-auth-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private AuthService authService;

    @Autowired
    private SesionActual sesionActual;

    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    @Test
    void loginConCredencialesDelAdminInicialFunciona() {
        AdminBootstrapResult.Credenciales credenciales = adminBootstrapResult.consumir()
                .orElseThrow(() -> new IllegalStateException("El admin inicial no se genero"));

        authService.autenticar(credenciales.username(), credenciales.password());

        assertThat(sesionActual.estaAutenticado()).isTrue();
        assertThat(sesionActual.obtenerUsuarioActual()).hasValueSatisfying(usuario -> {
            assertThat(usuario.getUsername()).isEqualTo("admin");
            assertThat(usuario.getRol()).isEqualTo(RolUsuario.ADMIN);
        });

        authService.cerrarSesion();
        assertThat(sesionActual.estaAutenticado()).isFalse();
    }

    @Test
    void loginConPasswordIncorrectaFalla() {
        assertThatThrownBy(() -> authService.autenticar("admin", "password-incorrecta-segura"))
                .isInstanceOf(CredencialesInvalidasException.class);
        assertThat(sesionActual.estaAutenticado()).isFalse();
    }

    @Test
    void loginConUsuarioInexistenteFalla() {
        assertThatThrownBy(() -> authService.autenticar("no-existe", "cualquier-cosa"))
                .isInstanceOf(CredencialesInvalidasException.class);
    }
}
