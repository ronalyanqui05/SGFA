package pe.edu.sigfa.common.persistence;

import java.time.Instant;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * SQLite no tiene un tipo TIMESTAMP nativo: las columnas de fecha se
 * declararon como TEXT (ISO-8601) en las migraciones. El @JdbcTypeCode
 * generico de Hibernate no sabe convertir Instant<->String directamente
 * (falla en tiempo de ejecucion, no en el arranque), asi que se hace
 * explicito con un converter. Aplicar con @Convert(converter =
 * InstantStringConverter.class) en cada campo Instant.
 */
@Converter
public class InstantStringConverter implements AttributeConverter<Instant, String> {

    @Override
    public String convertToDatabaseColumn(Instant attribute) {
        return attribute == null ? null : attribute.toString();
    }

    @Override
    public Instant convertToEntityAttribute(String dbData) {
        return dbData == null ? null : Instant.parse(dbData);
    }
}
