package pe.edu.sigfa.config;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Entidad de prueba end-to-end para la Fase 1: confirma que Flyway crea el
 * esquema y que Hibernate/JPA puede leerlo. El modelo de dominio real
 * (institucion, estudiantes, etc.) se agrega en la Fase 2.
 */
@Entity
@Table(name = "app_config")
public class AppConfig {

    @Id
    private String configKey;

    private String configValue;

    protected AppConfig() {
    }

    public String getConfigKey() {
        return configKey;
    }

    public String getConfigValue() {
        return configValue;
    }
}
