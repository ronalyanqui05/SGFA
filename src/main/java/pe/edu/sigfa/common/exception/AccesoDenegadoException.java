package pe.edu.sigfa.common.exception;

/** El usuario en sesion no tiene el rol requerido para la operacion. */
public class AccesoDenegadoException extends SigfaException {

    public AccesoDenegadoException(String message) {
        super(message);
    }
}
