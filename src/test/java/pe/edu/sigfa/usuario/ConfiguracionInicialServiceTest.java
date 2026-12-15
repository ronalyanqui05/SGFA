package pe.edu.sigfa.usuario;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.service.AuthService;
import pe.edu.sigfa.usuario.service.ConfiguracionInicialService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ConfiguracionInicialServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-config-inicial-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private ConfiguracionInicialService configuracionInicialService;
    @Autowired
    private AuthService authService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void elRegistroInicialCreaElAdministradorUnaSolaVez() {
        // una instalacion normal no lo pide
        assertThat(configuracionInicialService.estaPendiente()).isFalse();
        assertThatThrownBy(() -> configuracionInicialService.completar("maria", "Maria Perez", "clave12345", "clave12345"))
                .isInstanceOf(ValidacionException.class);

        // lo que deja el instalador en una PC nueva: cuentas de origen desactivadas y el registro pendiente
        jdbcTemplate.update("UPDATE usuarios SET activo = 0");
        jdbcTemplate.update("INSERT INTO app_config (config_key, config_value, updated_at) VALUES (?, '1', strftime('%Y-%m-%dT%H:%M:%SZ','now'))",
                ConfiguracionInicialService.CLAVE_PENDIENTE);
        assertThat(configuracionInicialService.estaPendiente()).isTrue();

        assertThatThrownBy(() -> configuracionInicialService.completar("", "Maria Perez", "clave12345", "clave12345"))
                .isInstanceOf(ValidacionException.class);
        assertThatThrownBy(() -> configuracionInicialService.completar("maria p", "Maria Perez", "clave12345", "clave12345"))
                .isInstanceOf(ValidacionException.class);
        assertThatThrownBy(() -> configuracionInicialService.completar("maria", "", "clave12345", "clave12345"))
                .isInstanceOf(ValidacionException.class);
        assertThatThrownBy(() -> configuracionInicialService.completar("maria", "Maria Perez", "corta", "corta"))
                .isInstanceOf(ValidacionException.class);
        assertThatThrownBy(() -> configuracionInicialService.completar("maria", "Maria Perez", "clave12345", "otraclave99"))
                .isInstanceOf(ValidacionException.class);
        // el usuario de la PC de origen (desactivado) no se puede reutilizar
        assertThatThrownBy(() -> configuracionInicialService.completar("admin", "Maria Perez", "clave12345", "clave12345"))
                .isInstanceOf(ValidacionException.class);
        assertThat(configuracionInicialService.estaPendiente()).isTrue();

        Usuario creado = configuracionInicialService.completar(" maria ", "Maria Perez", "clave12345", "clave12345");

        assertThat(creado.getUsername()).isEqualTo("maria");
        assertThat(creado.getRol()).isEqualTo(RolUsuario.ADMIN);
        assertThat(configuracionInicialService.estaPendiente()).isFalse();
        // puede entrar con su usuario y contrasena, y se registro en la auditoria
        authService.autenticar("maria", "clave12345");
        Integer auditorias = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'CONFIGURACION_INICIAL'", Integer.class);
        assertThat(auditorias).isEqualTo(1);
        // y no se puede volver a ejecutar
        assertThatThrownBy(() -> configuracionInicialService.completar("otro", "Otro", "clave12345", "clave12345"))
                .isInstanceOf(ValidacionException.class);
    }
}
