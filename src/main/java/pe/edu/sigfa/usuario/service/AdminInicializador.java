package pe.edu.sigfa.usuario.service;

import java.security.SecureRandom;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.repository.UsuarioRepository;

/**
 * Si la tabla de usuarios esta vacia (primera instalacion), crea un
 * administrador inicial con una contrasena aleatoria generada en cada
 * arranque -- nunca hardcodeada -- y la deja disponible una sola vez en
 * {@link AdminBootstrapResult} para que la UI la muestre al operador.
 */
@Component
public class AdminInicializador implements ApplicationRunner {

    private static final String ALFABETO =
            "ABCDEFGHJKMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789!@#$%";
    private static final int LONGITUD_PASSWORD = 16;

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditoriaService auditoriaService;
    private final AdminBootstrapResult bootstrapResult;
    private final SecureRandom random = new SecureRandom();

    public AdminInicializador(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
                               AuditoriaService auditoriaService, AdminBootstrapResult bootstrapResult) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditoriaService = auditoriaService;
        this.bootstrapResult = bootstrapResult;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (usuarioRepository.count() > 0) {
            return;
        }

        String username = "admin";
        String passwordGenerada = generarPasswordSegura();
        Usuario admin = new Usuario(username, passwordEncoder.encode(passwordGenerada), "Administrador", RolUsuario.ADMIN);
        usuarioRepository.save(admin);

        auditoriaService.registrar(null, "INICIALIZACION_ADMIN", "usuarios", admin.getId().toString(),
                "Usuario administrador inicial creado automaticamente");

        bootstrapResult.establecerCredenciales(username, passwordGenerada);
    }

    private String generarPasswordSegura() {
        StringBuilder sb = new StringBuilder(LONGITUD_PASSWORD);
        for (int i = 0; i < LONGITUD_PASSWORD; i++) {
            sb.append(ALFABETO.charAt(random.nextInt(ALFABETO.length())));
        }
        return sb.toString();
    }
}
