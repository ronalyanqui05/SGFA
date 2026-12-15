package pe.edu.sigfa.usuario;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.common.exception.AccesoDenegadoException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;
import pe.edu.sigfa.usuario.service.SesionActual;
import pe.edu.sigfa.usuario.service.UsuarioService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class UsuarioServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-usuarios-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private UsuarioService usuarioService;

    @Autowired
    private AuthService authService;

    @Autowired
    private SesionActual sesionActual;

    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;

    /**
     * Siempre vuelve a autenticar como ADMIN antes de cada test, sin
     * importar el estado en que un test anterior haya dejado la sesion
     * (p.ej. operadorNoPuedeGestionarUsuarios inicia sesion como operador
     * y no la restaura) -- SesionActual es un singleton compartido por
     * todos los metodos de esta clase, ya que Spring cachea un unico
     * ApplicationContext por clase de test.
     */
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
    void crearUsuarioComoAdminFunciona() {
        Usuario operador = usuarioService.crear("jperez", "claveSegura123", "Juan Perez", RolUsuario.OPERADOR);

        assertThat(operador.getId()).isNotNull();
        assertThat(operador.isActivo()).isTrue();
        assertThat(passwordEncoder.matches("claveSegura123", operador.getPasswordHash())).isTrue();
    }

    @Test
    void crearUsuarioConUsernameDuplicadoFalla() {
        usuarioService.crear("mgarcia", "claveSegura123", "Maria Garcia", RolUsuario.OPERADOR);

        assertThatThrownBy(() -> usuarioService.crear("mgarcia", "otraClaveSegura", "Otro Nombre", RolUsuario.OPERADOR))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void crearUsuarioConPasswordCortaFalla() {
        assertThatThrownBy(() -> usuarioService.crear("nuevo", "corta", "Nombre", RolUsuario.OPERADOR))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void operadorNoPuedeGestionarUsuarios() {
        Usuario operador = usuarioService.crear("operador1", "claveSegura123", "Operador Uno", RolUsuario.OPERADOR);
        authService.cerrarSesion();
        authService.autenticar("operador1", "claveSegura123");

        assertThatThrownBy(() -> usuarioService.crear("otro", "claveSegura123", "Otro", RolUsuario.OPERADOR))
                .isInstanceOf(AccesoDenegadoException.class);

        // limpieza: volver a loguearse como admin no es necesario, el test termina aqui
        assertThat(operador.getRol()).isEqualTo(RolUsuario.OPERADOR);
    }

    @Test
    void activarDesactivarYCambiarPasswordFuncionan() {
        Usuario operador = usuarioService.crear("carlos", "claveSegura123", "Carlos Ruiz", RolUsuario.OPERADOR);

        usuarioService.activarDesactivar(operador.getId(), false);
        assertThat(usuarioService.listar())
                .filteredOn(u -> u.getId().equals(operador.getId()))
                .allSatisfy(u -> assertThat(u.isActivo()).isFalse());

        usuarioService.cambiarPassword(operador.getId(), "claveNuevaSegura456");
        Usuario actualizado = usuarioService.listar().stream()
                .filter(u -> u.getId().equals(operador.getId()))
                .findFirst()
                .orElseThrow();
        assertThat(passwordEncoder.matches("claveNuevaSegura456", actualizado.getPasswordHash())).isTrue();
    }

    @Test
    void cualquierUsuarioCambiaSuPropiaContrasenaConfirmandoLaActual() {
        usuarioService.crear("marta", "claveSegura123", "Marta Diaz", RolUsuario.OPERADOR);
        authService.cerrarSesion();
        authService.autenticar("marta", "claveSegura123");

        assertThatThrownBy(() -> usuarioService.cambiarMiPassword("incorrecta", "claveNueva12345", "claveNueva12345"))
                .isInstanceOf(pe.edu.sigfa.common.exception.ValidacionException.class).hasMessageContaining("actual");
        assertThatThrownBy(() -> usuarioService.cambiarMiPassword("claveSegura123", "claveNueva12345", "otraDistinta999"))
                .hasMessageContaining("no coinciden");
        assertThatThrownBy(() -> usuarioService.cambiarMiPassword("claveSegura123", "corta", "corta"))
                .hasMessageContaining("al menos");
        assertThatThrownBy(() -> usuarioService.cambiarMiPassword("claveSegura123", "claveSegura123", "claveSegura123"))
                .hasMessageContaining("distinta");

        usuarioService.cambiarMiPassword("claveSegura123", "claveNueva12345", "claveNueva12345");
        // al volver a entrar solo sirve la nueva
        authService.cerrarSesion();
        assertThatThrownBy(() -> authService.autenticar("marta", "claveSegura123"))
                .isInstanceOf(pe.edu.sigfa.usuario.service.CredencialesInvalidasException.class);
        authService.autenticar("marta", "claveNueva12345");
    }
}
