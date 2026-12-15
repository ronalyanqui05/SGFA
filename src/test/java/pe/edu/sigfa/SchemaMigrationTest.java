package pe.edu.sigfa;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifica que las migraciones de la Fase 2 (esquema academico completo)
 * se aplican limpiamente sobre una base de datos nueva: existen todas las
 * tablas esperadas y el catalogo de situaciones academicas quedo sembrado.
 * @DirtiesContext fuerza un ApplicationContext propio (ver nota en
 * SigfaApplicationContextTests sobre el cacheo de contexto entre clases).
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SchemaMigrationTest {

    private static final Set<String> EXPECTED_TABLES = Set.of(
            "app_config",
            "instituciones",
            "programas_estudio",
            "planes_estudio",
            "ciclos",
            "cursos",
            "plan_cursos",
            "usuarios",
            "estudiantes",
            "trayectorias_academicas",
            "periodos_academicos",
            "situaciones_academicas",
            "registros_academicos",
            "auditoria",
            "fichas_generadas",
            "documentos_emitidos"
    );

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-schema-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void allDomainTablesExist() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' "
                        + "AND name <> 'flyway_schema_history'",
                String.class);

        assertThat(tables).containsExactlyInAnyOrderElementsOf(EXPECTED_TABLES);
    }

    @Test
    void situacionesAcademicasCatalogIsSeeded() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM situaciones_academicas", Integer.class);

        // 6 sembradas en V5 (Aprobado/Desaprobado/Pendiente/Convalidado/
        // Retirado/Recuperacion) + 5 de la escala literal en V9
        // (Destacado/Logrado/En proceso/Inicio/Previo al inicio).
        assertThat(count).isEqualTo(11);
    }

    @Test
    void foreignKeyEnforcementIsEnabled() {
        Integer fkEnabled = jdbcTemplate.queryForObject("PRAGMA foreign_keys", Integer.class);

        assertThat(fkEnabled).isEqualTo(1);
    }
}
