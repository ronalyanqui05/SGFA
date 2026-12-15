package pe.edu.sigfa.common.exception;

/** Datos de entrada invalidos (formato, duplicados, rangos, etc). */
public class ValidacionException extends SigfaException {

    public ValidacionException(String message) {
        super(message);
    }
}
