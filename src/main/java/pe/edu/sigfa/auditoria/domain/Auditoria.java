package pe.edu.sigfa.auditoria.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import pe.edu.sigfa.common.domain.IdentifiableEntity;
import pe.edu.sigfa.common.persistence.InstantStringConverter;

/**
 * Registro de auditoria: append-only. A proposito no expone setters ni
 * updated_at -- una vez creado, un registro de auditoria no se modifica
 * ni se elimina (seccion 23 del pedido original). Por eso extiende
 * IdentifiableEntity (solo id) y no BaseEntity (que agrega created_at/
 * updated_at, columnas que esta tabla no tiene -- usa "fecha" en su lugar).
 */
@Entity
@Table(name = "auditoria")
public class Auditoria extends IdentifiableEntity {

    // Long crudo a proposito (no @ManyToOne Usuario): el log de auditoria
    // debe quedar desacoplado de la entidad viva -- sin lazy-loading, sin
    // requerir que el usuario referenciado siga existiendo tal cual. Por
    // ser un Long mapeado a una columna INTEGER de SQLite (no un @Id),
    // necesita el mismo @JdbcTypeCode que IdentifiableEntity, y no lo
    // hereda automaticamente como lo haria un @ManyToOne.
    @Column(name = "usuario_id")
    @JdbcTypeCode(SqlTypes.INTEGER)
    private Long usuarioId;

    @Column(nullable = false)
    private String accion;

    private String entidad;

    @Column(name = "entidad_id")
    private String entidadId;

    private String detalle;

    @Column(nullable = false)
    @Convert(converter = InstantStringConverter.class)
    private Instant fecha;

    protected Auditoria() {
    }

    public Auditoria(Long usuarioId, String accion, String entidad, String entidadId, String detalle, Instant fecha) {
        this.usuarioId = usuarioId;
        this.accion = accion;
        this.entidad = entidad;
        this.entidadId = entidadId;
        this.detalle = detalle;
        this.fecha = fecha;
    }

    public Long getUsuarioId() {
        return usuarioId;
    }

    public String getAccion() {
        return accion;
    }

    public String getEntidad() {
        return entidad;
    }

    public String getEntidadId() {
        return entidadId;
    }

    public String getDetalle() {
        return detalle;
    }

    public Instant getFecha() {
        return fecha;
    }
}
