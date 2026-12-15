package pe.edu.sigfa.config;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Crea el directorio de datos de usuario de SIGFA y fija la URL del
 * datasource SQLite antes de que Spring construya el DataSource. Corre para
 * cualquier punto de entrada Spring (app grafica, tests, futuras
 * herramientas CLI), no solo desde la app JavaFX.
 */
public class SigfaEnvironmentPostProcessor implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String override = environment.getProperty("sigfa.home-dir");
        var homeDir = AppPaths.resolveHomeDir(override);
        AppPaths.sembrarDatosIniciales(homeDir, carpetaDatosIniciales());
        var paths = AppPaths.ensureDirectories(homeDir);

        Map<String, Object> props = new LinkedHashMap<>();
        props.put("sigfa.home-dir", paths.home().toString());
        props.put("sigfa.data-dir", paths.data().toString());
        props.put("sigfa.backups-dir", paths.backups().toString());
        props.put("sigfa.documents-dir", paths.documents().toString());
        props.put("sigfa.logs-dir", paths.logs().toString());
        props.put("sigfa.config-dir", paths.config().toString());
        props.put("sigfa.tessdata-dir", paths.tessdata().toString());
        props.put("spring.datasource.url",
                "jdbc:sqlite:" + paths.data().resolve("sigfa.db")
                        + "?journal_mode=WAL&synchronous=NORMAL&busy_timeout=5000&foreign_keys=on");

        environment.getPropertySources().addFirst(new MapPropertySource("sigfaResolvedPaths", props));
    }

    /** {@code datos-iniciales} junto al jar de la aplicacion instalada; null si se ejecuta desde clases (tests, IDE). */
    private static java.nio.file.Path carpetaDatosIniciales() {
        try {
            var origen = SigfaEnvironmentPostProcessor.class.getProtectionDomain().getCodeSource();
            if (origen == null) {
                return null;
            }
            java.nio.file.Path jar = java.nio.file.Path.of(origen.getLocation().toURI());
            return java.nio.file.Files.isRegularFile(jar) ? jar.resolveSibling("datos-iniciales") : null;
        } catch (Exception e) {
            return null;
        }
    }
}
