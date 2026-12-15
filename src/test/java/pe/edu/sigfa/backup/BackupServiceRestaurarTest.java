package pe.edu.sigfa.backup;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.backup.service.BackupService;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test dedicado para {@link BackupService#restaurar}: cierra el pool de
 * conexiones Hikari como parte de su contrato (ver su javadoc), asi que
 * va en su propia clase para no dejar sin base de datos a otros metodos
 * de test que comparten el mismo contexto de Spring cacheado. Tras la
 * restauracion se verifica el contenido del archivo con una conexion
 * JDBC cruda (no via Spring/Hikari, que ya quedo cerrado).
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BackupServiceRestaurarTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-backup-restaurar-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private InstitucionService institucionService;
    @Autowired
    private EstudianteService estudianteService;
    @Autowired
    private BackupService backupService;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;
    @Value("${sigfa.data-dir}")
    private String dataDir;

    @Test
    void restaurarReemplazaElContenidoPorElDelRespaldo() throws Exception {
        AdminBootstrapResult.Credenciales credenciales = adminBootstrapResult.consumir()
                .orElseThrow(() -> new IllegalStateException("El admin inicial no se genero"));
        authService.autenticar(credenciales.username(), credenciales.password());
        institucionService.guardar("IESPP Juliaca", "JULI", "Av. Principal 123", null, null);
        estudianteService.crear("PRE" + System.nanoTime(), null, "Antes", "DelBackup", null, null, null, null, null,
                null);

        Path backup = backupService.respaldar();

        estudianteService.crear("POST" + System.nanoTime(), null, "Despues", "DelBackup", null, null, null, null,
                null, null);
        assertThat(contarEstudiantes()).isEqualTo(2);

        backupService.restaurar(backup);

        assertThat(contarEstudiantes()).isEqualTo(1);
    }

    private int contarEstudiantes() throws Exception {
        String url = "jdbc:sqlite:" + Path.of(dataDir).resolve("sigfa.db");
        try (Connection conexion = DriverManager.getConnection(url);
             Statement sentencia = conexion.createStatement();
             ResultSet resultado = sentencia.executeQuery("SELECT COUNT(*) FROM estudiantes")) {
            resultado.next();
            return resultado.getInt(1);
        }
    }
}
