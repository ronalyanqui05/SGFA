package pe.edu.sigfa.backup;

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

import pe.edu.sigfa.backup.service.BackupService;
import pe.edu.sigfa.backup.service.InfoBackup;
import pe.edu.sigfa.common.exception.AccesoDenegadoException;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;
import pe.edu.sigfa.usuario.service.UsuarioService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cubre {@link BackupService#respaldar} y {@link BackupService#listar},
 * que no tocan el pool de conexiones. La restauracion (que si lo cierra,
 * ver el javadoc de BackupService) tiene su propia clase de test
 * ({@link BackupServiceRestaurarTest}) para no dejar el contexto de
 * Spring de esta clase con el DataSource muerto para los demas metodos.
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BackupServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-backup-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private InstitucionService institucionService;
    @Autowired
    private BackupService backupService;
    @Autowired
    private UsuarioService usuarioService;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;

    @BeforeEach
    void autenticarComoAdmin() {
        if (credencialesAdmin == null) {
            credencialesAdmin = adminBootstrapResult.consumir()
                    .orElseThrow(() -> new IllegalStateException("El admin inicial no se genero"));
        }
        authService.cerrarSesion();
        authService.autenticar(credencialesAdmin.username(), credencialesAdmin.password());

        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", "Av. Principal 123", null, null);
        }
    }

    @Test
    void respaldarCreaUnArchivoYListarLoIncluye() {
        Path archivo = backupService.respaldar();

        assertThat(Files.exists(archivo)).isTrue();
        assertThat(archivo.getFileName().toString()).startsWith("sigfa_").endsWith(".db");

        List<InfoBackup> backups = backupService.listar();
        assertThat(backups).anySatisfy(b -> assertThat(b.archivo()).isEqualTo(archivo));
    }

    @Test
    void requiereRolAdmin() {
        String usernameOperador = "operador" + System.nanoTime();
        usuarioService.crear(usernameOperador, "clave1234", "Operador de prueba", RolUsuario.OPERADOR);
        authService.cerrarSesion();
        authService.autenticar(usernameOperador, "clave1234");

        assertThatThrownBy(backupService::respaldar).isInstanceOf(AccesoDenegadoException.class);
        assertThatThrownBy(backupService::listar).isInstanceOf(AccesoDenegadoException.class);
    }
}
