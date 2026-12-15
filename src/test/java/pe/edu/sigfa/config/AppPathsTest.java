package pe.edu.sigfa.config;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AppPathsTest {

    @TempDir
    Path tempDir;

    @Test
    void ensureDirectoriesCreatesAllExpectedSubfolders() {
        Path home = tempDir.resolve(".sigfa");

        var paths = AppPaths.ensureDirectories(home);

        assertThat(Files.isDirectory(paths.home())).isTrue();
        assertThat(Files.isDirectory(paths.data())).isTrue();
        assertThat(Files.isDirectory(paths.backups())).isTrue();
        assertThat(Files.isDirectory(paths.documents())).isTrue();
        assertThat(Files.isDirectory(paths.logs())).isTrue();
        assertThat(Files.isDirectory(paths.config())).isTrue();
        assertThat(Files.isDirectory(paths.tessdata())).isTrue();
    }

    @Test
    void resolveHomeDirUsesOverrideWhenProvided() {
        Path resolved = AppPaths.resolveHomeDir(tempDir.resolve("custom").toString());

        assertThat(resolved).isEqualTo(tempDir.resolve("custom"));
    }

    @Test
    void resolveHomeDirFallsBackToUserHomeWhenNoOverride() {
        Path resolved = AppPaths.resolveHomeDir(null);

        assertThat(resolved.toString()).endsWith(AppPaths.DEFAULT_FOLDER_NAME);
    }

    @Test
    void sembrarDatosInicialesDejaLasCuentasDesactivadasYPideElRegistroInicial() throws Exception {
        Path semilla = tempDir.resolve("semilla");
        Files.createDirectories(semilla.resolve("data"));
        try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + semilla.resolve("data").resolve("sigfa.db"));
             var st = c.createStatement()) {
            st.executeUpdate("CREATE TABLE usuarios (id INTEGER PRIMARY KEY, username TEXT, activo INTEGER NOT NULL DEFAULT 1)");
            st.executeUpdate("CREATE TABLE app_config (config_key TEXT PRIMARY KEY, config_value TEXT, updated_at TEXT)");
            st.executeUpdate("CREATE TABLE estudiantes (id INTEGER PRIMARY KEY, nombres TEXT)");
            st.executeUpdate("CREATE TABLE instituciones (id INTEGER PRIMARY KEY, logo_path TEXT, fondo_login_path TEXT)");
            st.executeUpdate("CREATE TABLE fichas_generadas (id INTEGER PRIMARY KEY, archivo_path TEXT NOT NULL)");
            st.executeUpdate("INSERT INTO instituciones (logo_path, fondo_login_path) VALUES ('C:\\Users\\asus\\.sigfa\\config\\logo.png', NULL)");
            st.executeUpdate("INSERT INTO fichas_generadas (archivo_path) VALUES ('C:\\Users\\asus\\.sigfa\\documents\\ficha_1.pdf')");
            st.executeUpdate("INSERT INTO usuarios (username, activo) VALUES ('admin', 1), ('operador', 1)");
            st.executeUpdate("INSERT INTO app_config VALUES ('clave_edicion_notas_hash', 'xxx', NULL)");
            st.executeUpdate("INSERT INTO estudiantes (nombres) VALUES ('JUAN'), ('ROSA')");
        }
        Path home = tempDir.resolve("pc-nueva");

        AppPaths.sembrarDatosIniciales(home, semilla);

        try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + home.resolve("data").resolve("sigfa.db"));
             var st = c.createStatement()) {
            // los estudiantes viajan; las cuentas no se heredan
            var estudiantes = st.executeQuery("SELECT COUNT(*) FROM estudiantes");
            estudiantes.next();
            assertThat(estudiantes.getInt(1)).isEqualTo(2);
            var activos = st.executeQuery("SELECT COUNT(*) FROM usuarios WHERE activo = 1");
            activos.next();
            assertThat(activos.getInt(1)).isZero();
            var clave = st.executeQuery("SELECT COUNT(*) FROM app_config WHERE config_key = 'clave_edicion_notas_hash'");
            clave.next();
            assertThat(clave.getInt(1)).isZero();
            var pendiente = st.executeQuery("SELECT config_value FROM app_config WHERE config_key = 'configuracion_inicial_pendiente'");
            assertThat(pendiente.next()).isTrue();
            assertThat(pendiente.getString(1)).isEqualTo("1");
            // las rutas de la PC de origen apuntan ahora a la carpeta de esta PC
            var logo = st.executeQuery("SELECT logo_path, fondo_login_path FROM instituciones");
            logo.next();
            assertThat(logo.getString(1)).isEqualTo(home + java.io.File.separator + "config\\logo.png");
            assertThat(logo.getString(2)).isNull();
            var ficha = st.executeQuery("SELECT archivo_path FROM fichas_generadas");
            ficha.next();
            assertThat(ficha.getString(1)).isEqualTo(home + java.io.File.separator + "documents\\ficha_1.pdf");
        }

        // una segunda llamada no vuelve a tocar una base que ya existe
        try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + home.resolve("data").resolve("sigfa.db"));
             var st = c.createStatement()) {
            st.executeUpdate("UPDATE usuarios SET activo = 1 WHERE username = 'admin'");
        }
        AppPaths.sembrarDatosIniciales(home, semilla);
        try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + home.resolve("data").resolve("sigfa.db"));
             var st = c.createStatement()) {
            var activos = st.executeQuery("SELECT COUNT(*) FROM usuarios WHERE activo = 1");
            activos.next();
            assertThat(activos.getInt(1)).isEqualTo(1);
        }
    }
}
