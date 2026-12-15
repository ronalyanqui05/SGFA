package pe.edu.sigfa.shell;

import javafx.event.Event;
import javafx.event.EventType;

/**
 * Evento burbujeante que una pantalla dispara sobre cualquiera de sus nodos
 * (p. ej. {@code tabla.fireEvent(new CerrarVistaEvent())}) para pedir al host
 * que vuelva a la vista anterior. Evita que cada controller tenga que conocer
 * al {@link NavigationService}.
 */
public class CerrarVistaEvent extends Event {

    public static final EventType<CerrarVistaEvent> CERRAR_VISTA =
            new EventType<>(Event.ANY, "CERRAR_VISTA");

    public CerrarVistaEvent() {
        super(CERRAR_VISTA);
    }
}
