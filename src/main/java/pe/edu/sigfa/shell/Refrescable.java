package pe.edu.sigfa.shell;

/**
 * Lo implementa un controller que necesita releer sus datos cuando vuelve
 * a quedar visible sin haberse recargado desde cero -- el caso tipico es
 * una pestana dentro de un TabPane con varias pestanas cargadas de una
 * sola vez via {@code fx:include} (ver catalogos.fxml): si se crea un
 * Plan en la pestana "Planes" y se cambia a la pestana "Ciclos", el combo
 * de planes de esa segunda pestana quedaria desactualizado porque su
 * propio {@code initialize()} solo corrio una vez, al abrir la pantalla
 * -- sin esto, el unico jeito de verlo actualizado era cerrar la pantalla
 * y volver a entrar.
 */
public interface Refrescable {

    void refrescarAlMostrar();
}
