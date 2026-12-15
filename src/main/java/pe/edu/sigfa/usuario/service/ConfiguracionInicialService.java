package pe.edu.sigfa.usuario.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.repository.UsuarioRepository;

/**
 * Registro del primer usuario en una PC nueva. Cuando el instalador trae los datos de los estudiantes, las cuentas de
 * la PC de origen llegan desactivadas ({@link pe.edu.sigfa.config.AppPaths#sembrarDatosIniciales}) y queda marcada la
 * configuracion inicial como pendiente: al abrir la app por primera vez se pide crear el administrador (usuario y
 * contrasena propios), una sola vez. Mientras esta pendiente no hay ninguna cuenta activa con la que entrar.
 */
@Service
public class ConfiguracionInicialService {

    public static final String CLAVE_PENDIENTE = "configuracion_inicial_pendiente";
    private static final int LONGITUD_MINIMA_PASSWORD = 8;

    private final JdbcTemplate jdbcTemplate;
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditoriaService auditoriaService;

    public ConfiguracionInicialService(JdbcTemplate jdbcTemplate, UsuarioRepository usuarioRepository,
                                        PasswordEncoder passwordEncoder, AuditoriaService auditoriaService) {
        this.jdbcTemplate = jdbcTemplate;
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditoriaService = auditoriaService;
    }

    public boolean estaPendiente() {
        return !jdbcTemplate.query("SELECT config_value FROM app_config WHERE config_key = ? AND config_value = '1'",
                (rs, n) -> rs.getString(1), CLAVE_PENDIENTE).isEmpty();
    }

    /** Crea el administrador de esta PC y da por terminada la configuracion inicial. No necesita sesion. */
    @Transactional
    public Usuario completar(String username, String nombres, String password, String confirmacion) {
        if (!estaPendiente()) {
            throw new ValidacionException("La configuracion inicial ya se realizo en esta PC.");
        }
        String usuario = username == null ? "" : username.trim();
        if (usuario.isEmpty()) {
            throw new ValidacionException("El nombre de usuario es obligatorio.");
        }
        if (usuario.chars().anyMatch(Character::isWhitespace)) {
            throw new ValidacionException("El nombre de usuario no puede tener espacios.");
        }
        if (nombres == null || nombres.isBlank()) {
            throw new ValidacionException("Escriba sus nombres y apellidos.");
        }
        if (password == null || password.length() < LONGITUD_MINIMA_PASSWORD) {
            throw new ValidacionException("La contrasena debe tener al menos " + LONGITUD_MINIMA_PASSWORD + " caracteres.");
        }
        if (!password.equals(confirmacion)) {
            throw new ValidacionException("La contrasena y su confirmacion no coinciden.");
        }
        if (usuarioRepository.existsByUsername(usuario)) {
            throw new ValidacionException("El usuario '" + usuario + "' ya existe (es una cuenta de la PC de origen, desactivada). "
                    + "Elija otro nombre de usuario.");
        }

        Usuario admin = new Usuario(usuario, passwordEncoder.encode(password), nombres.trim(), RolUsuario.ADMIN);
        usuarioRepository.save(admin);
        jdbcTemplate.update("DELETE FROM app_config WHERE config_key = ?", CLAVE_PENDIENTE);
        auditoriaService.registrar(admin, "CONFIGURACION_INICIAL", "usuarios", admin.getId().toString(),
                "Administrador registrado al instalar: " + usuario);
        return admin;
    }
}
