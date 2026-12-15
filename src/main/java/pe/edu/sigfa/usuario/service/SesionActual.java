package pe.edu.sigfa.usuario.service;

import java.util.Optional;

import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.AccesoDenegadoException;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.domain.Usuario;

/**
 * SIGFA es una app de escritorio monousuario por proceso: esta es la unica
 * sesion activa a la vez, sin necesidad de un contexto por-hilo/por-request.
 */
@Component
public class SesionActual {

    private Usuario usuarioActual;

    public void iniciar(Usuario usuario) {
        this.usuarioActual = usuario;
    }

    public void cerrar() {
        this.usuarioActual = null;
    }

    public Optional<Usuario> obtenerUsuarioActual() {
        return Optional.ofNullable(usuarioActual);
    }

    public boolean estaAutenticado() {
        return usuarioActual != null;
    }

    public void requerirRol(RolUsuario rol) {
        if (usuarioActual == null || usuarioActual.getRol() != rol) {
            throw new AccesoDenegadoException("Esta accion requiere el rol " + rol + ".");
        }
    }

    /** Para operaciones abiertas a cualquier rol (ADMIN u OPERADOR), pero no anonimas. */
    public void requerirAutenticacion() {
        if (usuarioActual == null) {
            throw new AccesoDenegadoException("Debe iniciar sesion para realizar esta accion.");
        }
    }
}
