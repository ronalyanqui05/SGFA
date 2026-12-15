package pe.edu.sigfa.nota.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * La clave que se pide para MODIFICAR una nota ya registrada. Es independiente de la contrasena de inicio de sesion: la define
 * el administrador (confirmando su contrasena de acceso) y se guarda cifrada en app_config. Agregar notas nuevas no la pide.
 */
@Service
public class ClaveEdicionNotasService {

    static final String CLAVE_CONFIG = "clave_edicion_notas_hash";
    static final int LONGITUD_MINIMA = 8;

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public ClaveEdicionNotasService(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder, SesionActual sesionActual,
                                    AuditoriaService auditoriaService) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public boolean estaDefinida() {
        return hashGuardado() != null;
    }

    /**
     * Define o cambia la clave. Solo ADMIN, y debe confirmar su contrasena de ACCESO (asi tambien se puede recuperar si se
     * olvido la clave de edicion). La clave nueva debe ser distinta de la contrasena de acceso.
     */
    @Transactional(noRollbackFor = ValidacionException.class)
    public void definir(String nueva, String confirmacion, String contrasenaDeAcceso) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        Usuario admin = sesionActual.obtenerUsuarioActual().orElseThrow();
        if (contrasenaDeAcceso == null || !passwordEncoder.matches(contrasenaDeAcceso, admin.getPasswordHash())) {
            auditoriaService.registrar(admin, "CLAVE_INCORRECTA", "app_config", CLAVE_CONFIG,
                    "Contrasena de acceso incorrecta al definir la clave de edicion de notas");
            throw new ValidacionException("Su contrasena de acceso no es correcta.");
        }
        if (nueva == null || nueva.length() < LONGITUD_MINIMA) {
            throw new ValidacionException("La clave de edicion debe tener al menos " + LONGITUD_MINIMA + " caracteres.");
        }
        if (!nueva.equals(confirmacion)) {
            throw new ValidacionException("La clave nueva y su confirmacion no coinciden.");
        }
        if (passwordEncoder.matches(nueva, admin.getPasswordHash())) {
            throw new ValidacionException("La clave de edicion debe ser distinta de su contrasena de acceso.");
        }
        jdbcTemplate.update("INSERT INTO app_config (config_key, config_value, updated_at) VALUES (?, ?, datetime('now')) "
                + "ON CONFLICT(config_key) DO UPDATE SET config_value = excluded.config_value, updated_at = datetime('now')",
                CLAVE_CONFIG, passwordEncoder.encode(nueva));
        auditoriaService.registrar(admin, "DEFINIR_CLAVE_EDICION_NOTAS", "app_config", CLAVE_CONFIG, null);
    }

    /** Lanza ValidacionException si la clave no esta definida o no coincide; el intento fallido queda en la auditoria. */
    @Transactional(noRollbackFor = ValidacionException.class)
    public void verificar(String clave) {
        sesionActual.requerirAutenticacion();
        String hash = hashGuardado();
        if (hash == null) {
            throw new ValidacionException("La clave de edicion de notas aun no esta definida. El administrador debe definirla.");
        }
        if (clave == null || clave.isEmpty() || !passwordEncoder.matches(clave, hash)) {
            auditoriaService.registrar(sesionActual.obtenerUsuarioActual().orElse(null), "CLAVE_INCORRECTA", "app_config",
                    CLAVE_CONFIG, "Clave de edicion de notas incorrecta");
            throw new ValidacionException("Clave de edicion incorrecta. No se guardaron los cambios.");
        }
    }

    private String hashGuardado() {
        return jdbcTemplate.query("SELECT config_value FROM app_config WHERE config_key = ?",
                rs -> rs.next() ? rs.getString(1) : null, CLAVE_CONFIG);
    }
}
