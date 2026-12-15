package pe.edu.sigfa.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Resuelve y crea el directorio de datos de usuario de SIGFA
 * ({@code %USERPROFILE%\.sigfa} por defecto). No depende de Spring para
 * que sea trivialmente testeable.
 */
public final class AppPaths {

    public static final String DEFAULT_FOLDER_NAME = ".sigfa";

    private AppPaths() {
    }

    public static Path resolveHomeDir(String override) {
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        return Path.of(System.getProperty("user.home"), DEFAULT_FOLDER_NAME);
    }

    /**
     * Si la instalacion trae una carpeta {@code datos-iniciales} junto al jar (ver scripts/build-installer.ps1) y esta PC
     * todavia no tiene base de datos, la copia al directorio de datos. Nunca pisa una base existente.
     */
    public static void sembrarDatosIniciales(Path homeDir, Path semilla) {
        if (semilla == null || !Files.isDirectory(semilla) || Files.exists(homeDir.resolve("data").resolve("sigfa.db"))) {
            return;
        }
        try (var archivos = Files.walk(semilla)) {
            for (Path origen : (Iterable<Path>) archivos::iterator) {
                Path destino = homeDir.resolve(semilla.relativize(origen).toString());
                if (Files.isDirectory(origen)) {
                    Files.createDirectories(destino);
                } else if (!Files.exists(destino)) {
                    Files.createDirectories(destino.getParent());
                    Files.copy(origen, destino);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudieron copiar los datos iniciales a " + homeDir, e);
        }
        Path base = homeDir.resolve("data").resolve("sigfa.db");
        if (!Files.exists(base)) {
            return;
        }
        try {
            prepararCuentasDeLaNuevaPC(base, homeDir);
        } catch (RuntimeException e) {
            // sin esto la PC nueva quedaria con las cuentas de la PC de origen: se descarta la copia y se reintenta al abrir
            try {
                Files.deleteIfExists(base);
            } catch (IOException ignorado) {
                // el error original es el que importa
            }
            throw e;
        }
    }

    /**
     * La base que viaja en el instalador trae los estudiantes y las notas, pero no se heredan cuentas: las de la PC de
     * origen quedan desactivadas (siguen ahi para el historial), se borra la clave de edicion de notas y se marca la
     * configuracion inicial como pendiente, para que el primer arranque pida registrar el administrador de esta PC.
     */
    static void prepararCuentasDeLaNuevaPC(Path base, Path homeDir) {
        try (var conexion = java.sql.DriverManager.getConnection("jdbc:sqlite:" + base);
             var st = conexion.createStatement()) {
            st.executeUpdate("UPDATE usuarios SET activo = 0");
            st.executeUpdate("DELETE FROM app_config WHERE config_key = 'clave_edicion_notas_hash'");
            st.executeUpdate("INSERT INTO app_config (config_key, config_value, updated_at) VALUES "
                    + "('configuracion_inicial_pendiente', '1', strftime('%Y-%m-%dT%H:%M:%SZ', 'now')) "
                    + "ON CONFLICT(config_key) DO UPDATE SET config_value = '1'");
            // la base guarda rutas absolutas de la PC de origen (logo, fichas y documentos emitidos): se llevan a esta PC
            String prefijo = homeDir.toString() + java.io.File.separator;
            for (String[] tablaColumna : new String[][] {{"instituciones", "logo_path"}, {"instituciones", "fondo_login_path"},
                    {"fichas_generadas", "archivo_path"}, {"documentos_emitidos", "archivo_path"}}) {
                String tabla = tablaColumna[0];
                String col = tablaColumna[1];
                try (var existe = conexion.prepareStatement("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?")) {
                    existe.setString(1, tabla);
                    if (!existe.executeQuery().next()) {
                        continue;
                    }
                }
                try (var ps = conexion.prepareStatement("UPDATE " + tabla + " SET " + col + " = ? || substr(" + col
                        + ", instr(" + col + ", '.sigfa\\') + 7) WHERE " + col + " IS NOT NULL AND instr(" + col + ", '.sigfa\\') > 0")) {
                    ps.setString(1, prefijo);
                    ps.executeUpdate();
                }
            }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("No se pudieron preparar las cuentas de la base inicial.", e);
        }
    }

    public static SigfaPaths ensureDirectories(Path homeDir) {
        Path data = homeDir.resolve("data");
        Path backups = homeDir.resolve("backups");
        Path documents = homeDir.resolve("documents");
        Path logs = homeDir.resolve("logs");
        Path config = homeDir.resolve("config");
        // Tesseract (OCR, ver pe.edu.sigfa.ocr) necesita los .traineddata en
        // una ruta real de disco -- no puede leerlos desde dentro del jar.
        Path tessdata = homeDir.resolve("tessdata");
        try {
            for (Path p : List.of(homeDir, data, backups, documents, logs, config, tessdata)) {
                Files.createDirectories(p);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "No se pudo crear el directorio de datos de SIGFA en " + homeDir, e);
        }
        return new SigfaPaths(homeDir, data, backups, documents, logs, config, tessdata);
    }

    public record SigfaPaths(Path home, Path data, Path backups, Path documents, Path logs, Path config,
                              Path tessdata) {
    }
}
