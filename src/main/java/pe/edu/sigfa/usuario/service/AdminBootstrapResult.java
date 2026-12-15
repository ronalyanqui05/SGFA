package pe.edu.sigfa.usuario.service;

import java.util.Optional;

import org.springframework.stereotype.Component;

/**
 * Contenedor de un solo uso para la contrasena generada del administrador
 * inicial: {@link #consumir()} la entrega una unica vez y la descarta, para
 * que no permanezca en memoria mas tiempo del necesario para mostrarla.
 */
@Component
public class AdminBootstrapResult {

    private String username;
    private String password;

    public synchronized void establecerCredenciales(String username, String password) {
        this.username = username;
        this.password = password;
    }

    public synchronized Optional<Credenciales> consumir() {
        if (password == null) {
            return Optional.empty();
        }
        Credenciales credenciales = new Credenciales(username, password);
        username = null;
        password = null;
        return Optional.of(credenciales);
    }

    public record Credenciales(String username, String password) {
    }
}
