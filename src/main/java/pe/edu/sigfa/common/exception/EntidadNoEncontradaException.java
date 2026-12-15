package pe.edu.sigfa.common.exception;

/** El identificador solicitado no corresponde a un registro existente. */
public class EntidadNoEncontradaException extends SigfaException {

    public EntidadNoEncontradaException(String message) {
        super(message);
    }
}
