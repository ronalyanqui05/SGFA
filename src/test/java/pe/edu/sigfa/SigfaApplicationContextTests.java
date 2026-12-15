package pe.edu.sigfa;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.config.AppConfigRepository;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Arranca el contexto Spring completo (sin JavaFX) contra un directorio de
 * datos temporal y aislado, validando que Flyway corrio y que JPA lee
 * datos reales. El home dir se fija via system property ANTES de que el
 * contexto se cree, porque SigfaEnvironmentPostProcessor corre antes de que
 * cualquier propiedad de test (@TestPropertySource) se aplique al entorno.
 *
 * @DirtiesContext es obligatorio aqui: sin el, Spring cachea y reutiliza el
 * ApplicationContext entre clases de test con la misma configuracion
 * (@SpringBootTest sin diferenciadores), por lo que el home dir aislado de
 * OTRA clase de test ganaria silenciosamente y esta prueba correria contra
 * una base de datos ajena.
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SigfaApplicationContextTests {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private AppConfigRepository appConfigRepository;

    @Test
    void contextLoadsAndBaselineMigrationRan() {
        assertThat(appConfigRepository.findById("app_name"))
                .hasValueSatisfying(cfg -> assertThat(cfg.getConfigValue()).isEqualTo("SIGFA"));
    }
}
