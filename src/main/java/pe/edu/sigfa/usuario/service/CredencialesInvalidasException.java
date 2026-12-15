package pe.edu.sigfa.usuario.service;

import pe.edu.sigfa.common.exception.SigfaException;

public class CredencialesInvalidasException extends SigfaException {

    public CredencialesInvalidasException() {
        super("Usuario o contrasena incorrectos.");
    }
}
