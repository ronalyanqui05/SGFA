package pe.edu.sigfa.common.exception;

/**
 * Base para excepciones de negocio de SIGFA. El mensaje debe ser
 * comprensible para el usuario final (seccion 33: no exponer detalles
 * tecnicos en la UI), ya que los controllers lo muestran tal cual.
 */
public class SigfaException extends RuntimeException {

    public SigfaException(String message) {
        super(message);
    }

    public SigfaException(String message, Throwable cause) {
        super(message, cause);
    }
}
