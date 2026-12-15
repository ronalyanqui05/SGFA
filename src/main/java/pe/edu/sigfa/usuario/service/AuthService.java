package pe.edu.sigfa.usuario.service;

import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.repository.UsuarioRepository;

@Service
public class AuthService {

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public AuthService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
                        SesionActual sesionActual, AuditoriaService auditoriaService) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    @Transactional
    public Usuario autenticar(String username, String rawPassword) {
        Optional<Usuario> usuarioOpt = usuarioRepository.findByUsername(username);
        if (usuarioOpt.isEmpty() || !passwordEncoder.matches(rawPassword, usuarioOpt.get().getPasswordHash())) {
            auditoriaService.registrar(null, "LOGIN_FALLIDO", "usuarios", username, "Credenciales invalidas");
            throw new CredencialesInvalidasException();
        }

        Usuario usuario = usuarioOpt.get();
        if (!usuario.isActivo()) {
            auditoriaService.registrar(usuario, "LOGIN_FALLIDO", "usuarios", username, "Usuario inactivo");
            throw new UsuarioInactivoException();
        }

        sesionActual.iniciar(usuario);
        auditoriaService.registrar(usuario, "LOGIN", "usuarios", usuario.getId().toString(), null);
        return usuario;
    }

    public void cerrarSesion() {
        sesionActual.obtenerUsuarioActual().ifPresent(usuario ->
                auditoriaService.registrar(usuario, "LOGOUT", "usuarios", usuario.getId().toString(), null));
        sesionActual.cerrar();
    }
}
