package pe.edu.sigfa.usuario.service;

import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.repository.UsuarioRepository;

/**
 * Todas las operaciones de este servicio son exclusivas del rol ADMIN
 * (seccion 21 del pedido original: crear, editar, activar/desactivar y
 * cambiar contrasena de usuarios son capacidades del administrador).
 */
@Service
public class UsuarioService {

    private static final int LONGITUD_MINIMA_PASSWORD = 8;

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public UsuarioService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
                           SesionActual sesionActual, AuditoriaService auditoriaService) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public List<Usuario> listar() {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        return usuarioRepository.findAll();
    }

    @Transactional
    public Usuario crear(String username, String passwordPlano, String nombres, RolUsuario rol) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        validarUsername(username);
        validarPassword(passwordPlano);
        if (usuarioRepository.existsByUsername(username)) {
            throw new ValidacionException("Ya existe un usuario con el nombre '" + username + "'.");
        }

        Usuario usuario = new Usuario(username, passwordEncoder.encode(passwordPlano), nombres, rol);
        usuarioRepository.save(usuario);
        registrarAuditoria("CREAR_USUARIO", usuario, "username=" + username + ", rol=" + rol);
        return usuario;
    }

    @Transactional
    public Usuario editar(Long id, String nombres, RolUsuario rol) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        Usuario usuario = obtenerOLanzar(id);
        usuario.setNombres(nombres);
        usuario.setRol(rol);
        registrarAuditoria("EDITAR_USUARIO", usuario, "nombres=" + nombres + ", rol=" + rol);
        return usuario;
    }

    @Transactional
    public Usuario activarDesactivar(Long id, boolean activo) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        Usuario usuario = obtenerOLanzar(id);
        usuario.setActivo(activo);
        registrarAuditoria(activo ? "ACTIVAR_USUARIO" : "DESACTIVAR_USUARIO", usuario, null);
        return usuario;
    }

    @Transactional(noRollbackFor = ValidacionException.class)
    public void cambiarPassword(Long id, String nuevaPasswordPlano) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        validarPassword(nuevaPasswordPlano);
        Usuario usuario = obtenerOLanzar(id);
        usuario.setPasswordHash(passwordEncoder.encode(nuevaPasswordPlano));
        registrarAuditoria("CAMBIAR_PASSWORD", usuario, null);
    }

    /**
     * Cada usuario cambia su PROPIA contrasena (cualquier rol): debe confirmar la actual. La sesion abierta se actualiza para
     * que las confirmaciones posteriores (p. ej. editar notas) usen la contrasena nueva.
     */
    @Transactional(noRollbackFor = ValidacionException.class)
    public void cambiarMiPassword(String actualPlano, String nuevaPlano, String confirmacionPlano) {
        sesionActual.requerirAutenticacion();
        Usuario usuario = obtenerOLanzar(sesionActual.obtenerUsuarioActual().orElseThrow().getId());
        if (actualPlano == null || !passwordEncoder.matches(actualPlano, usuario.getPasswordHash())) {
            auditoriaService.registrar(usuario, "CLAVE_INCORRECTA", "usuarios", usuario.getId().toString(),
                    "Contrasena actual incorrecta al cambiar la contrasena");
            throw new ValidacionException("La contrasena actual no es correcta.");
        }
        if (nuevaPlano == null || !nuevaPlano.equals(confirmacionPlano)) {
            throw new ValidacionException("La contrasena nueva y su confirmacion no coinciden.");
        }
        validarPassword(nuevaPlano);
        if (nuevaPlano.equals(actualPlano)) {
            throw new ValidacionException("La contrasena nueva debe ser distinta de la actual.");
        }
        usuario.setPasswordHash(passwordEncoder.encode(nuevaPlano));
        registrarAuditoria("CAMBIAR_PASSWORD_PROPIA", usuario, null);
        sesionActual.iniciar(usuario);
    }

    private Usuario obtenerOLanzar(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Usuario no encontrado: id=" + id));
    }

    private void validarUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new ValidacionException("El nombre de usuario es obligatorio.");
        }
    }

    private void validarPassword(String password) {
        if (password == null || password.length() < LONGITUD_MINIMA_PASSWORD) {
            throw new ValidacionException("La contrasena debe tener al menos " + LONGITUD_MINIMA_PASSWORD + " caracteres.");
        }
    }

    private void registrarAuditoria(String accion, Usuario usuarioAfectado, String detalle) {
        Usuario actor = sesionActual.obtenerUsuarioActual().orElse(null);
        String detalleCompleto = "usuario_afectado_id=" + usuarioAfectado.getId()
                + (detalle != null ? ", " + detalle : "");
        auditoriaService.registrar(actor, accion, "usuarios", usuarioAfectado.getId().toString(), detalleCompleto);
    }
}
