package pe.edu.sigfa.institucion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.common.exception.AccesoDenegadoException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.institucion.domain.Institucion;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InstitucionServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-institucion-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private InstitucionService institucionService;

    @Autowired
    private AuthService authService;

    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    @TempDir
    Path tempDir;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;

    // Mismo patron que UsuarioServiceTest: siempre re-autenticar como ADMIN
    // antes de cada test, sin importar en que estado dejo la sesion el test
    // anterior (el ApplicationContext -- y por lo tanto SesionActual -- se
    // comparte entre todos los metodos de esta clase).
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
    void obtenerPrincipalEstaVacioHastaQueSeGuardaAlgo() {
        assertThat(institucionService.obtenerPrincipal()).isEmpty();

        institucionService.guardar("Escuela de prueba", null, null, null, null);

        assertThat(institucionService.obtenerPrincipal()).isPresent();
    }

    @Test
    void guardarCreaLaPrimeraVezYActualizaLaSegunda() {
        Institucion creada = institucionService.guardar(
                "IESPP Juliaca", "JULI", "Av. Principal 123", "051-123456", "contacto@juliaca.edu.pe");
        Long id = creada.getId();

        Institucion actualizada = institucionService.guardar(
                "IESPP Juliaca (actualizado)", "JULI", "Av. Principal 456", "051-654321", "nuevo@juliaca.edu.pe");

        assertThat(actualizada.getId()).isEqualTo(id);
        assertThat(actualizada.getNombre()).isEqualTo("IESPP Juliaca (actualizado)");
        assertThat(actualizada.getDireccion()).isEqualTo("Av. Principal 456");
        assertThat(institucionService.obtenerPrincipal()).hasValueSatisfying(
                i -> assertThat(i.getNombre()).isEqualTo("IESPP Juliaca (actualizado)"));
    }

    @Test
    void guardarSinSesionAdminFalla() {
        authService.cerrarSesion();

        assertThatThrownBy(() -> institucionService.guardar("Cualquiera", null, null, null, null))
                .isInstanceOf(AccesoDenegadoException.class);
    }

    @Test
    void guardarConNombreVacioFalla() {
        assertThatThrownBy(() -> institucionService.guardar("   ", null, null, null, null))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void actualizarLogoCopiaElArchivoAlDirectorioDeConfiguracion() throws IOException {
        institucionService.guardar("Institucion con logo", null, null, null, null);

        Path logoOrigen = tempDir.resolve("logo-original.png");
        Files.write(logoOrigen, new byte[]{(byte) 0x89, 'P', 'N', 'G'});

        Institucion actualizada = institucionService.actualizarLogo(logoOrigen);

        assertThat(actualizada.getLogoPath()).isNotBlank();
        Path logoDestino = Path.of(actualizada.getLogoPath());
        assertThat(Files.exists(logoDestino)).isTrue();
        assertThat(logoDestino.getFileName().toString()).isEqualTo("logo.png");
    }

    @Test
    void actualizarLogoConExtensionNoPermitidaFalla() {
        institucionService.guardar("Institucion con logo invalido", null, null, null, null);
        Path archivoInvalido = tempDir.resolve("logo.gif");

        assertThatThrownBy(() -> institucionService.actualizarLogo(archivoInvalido))
                .isInstanceOf(ValidacionException.class);
    }
}
