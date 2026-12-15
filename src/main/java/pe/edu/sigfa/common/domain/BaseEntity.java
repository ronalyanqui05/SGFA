package pe.edu.sigfa.common.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;

import pe.edu.sigfa.common.persistence.InstantStringConverter;

/**
 * Superclase comun para entidades de dominio con auditoria de fecha
 * (created_at/updated_at). Entidades sin esas columnas (p.ej. Auditoria,
 * que es su propio log inmutable) extienden {@link IdentifiableEntity}
 * directamente en vez de esta clase.
 * Nota: cuando se implemente soporte multi-institucion se agregara aqui
 * una columna institutionId + filtro Hibernate.
 */
@MappedSuperclass
public abstract class BaseEntity extends IdentifiableEntity {

    // SQLite no tiene un tipo TIMESTAMP nativo -- todas las columnas de
    // fecha se declararon como TEXT (ISO-8601) en las migraciones. Se usa
    // un AttributeConverter explicito en vez de @JdbcTypeCode(VARCHAR):
    // ese enfoque pasa la validacion de esquema pero falla en tiempo de
    // ejecucion porque Hibernate no sabe convertir Instant<->String de
    // forma generica.
    @Column(name = "created_at", nullable = false, updatable = false)
    @Convert(converter = InstantStringConverter.class)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    @Convert(converter = InstantStringConverter.class)
    private Instant updatedAt;

    @PrePersist
    protected void alCrear() {
        Instant ahora = Instant.now();
        createdAt = ahora;
        updatedAt = ahora;
    }

    @PreUpdate
    protected void alActualizar() {
        updatedAt = Instant.now();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
