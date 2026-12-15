package pe.edu.sigfa.common.domain;

import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Superclase con el id compartido por todas las entidades.
 *
 * SQLite solo habilita el alias de rowid (y por lo tanto AUTOINCREMENT)
 * cuando la columna esta declarada exactamente como "INTEGER PRIMARY KEY"
 * -- nunca "BIGINT PRIMARY KEY" (SQLite rechaza AUTOINCREMENT en cualquier
 * otro tipo). El driver JDBC entonces reporta esa columna como
 * Types.INTEGER, no Types.BIGINT. Sin este @JdbcTypeCode, Hibernate espera
 * "bigint" para todo campo Long y ddl-auto=validate falla con "wrong
 * column type" en CADA entidad. Centralizarlo aqui evita repetir la
 * anotacion (y el riesgo de olvidarla) en cada entidad nueva.
 */
@MappedSuperclass
public abstract class IdentifiableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @JdbcTypeCode(SqlTypes.INTEGER)
    private Long id;

    public Long getId() {
        return id;
    }
}
