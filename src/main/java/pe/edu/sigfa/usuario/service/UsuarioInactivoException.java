package pe.edu.sigfa.usuario.service;

import pe.edu.sigfa.common.exception.SigfaException;

public class UsuarioInactivoException extends SigfaException {

    public UsuarioInactivoException() {
        super("Este usuario esta inactivo. Contacte al administrador.");
    }
}
