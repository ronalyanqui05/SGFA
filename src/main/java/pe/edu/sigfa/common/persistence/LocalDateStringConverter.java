package pe.edu.sigfa.common.persistence;

import java.time.LocalDate;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Mismo motivo que {@link InstantStringConverter}: las columnas de fecha
 * de SQLite son TEXT, y Hibernate no convierte LocalDate<->String de
 * forma generica via @JdbcTypeCode. LocalDate.toString()/parse() ya usan
 * el formato ISO-8601 (yyyy-MM-dd), asi que la conversion es directa.
 */
@Converter
public class LocalDateStringConverter implements AttributeConverter<LocalDate, String> {

    @Override
    public String convertToDatabaseColumn(LocalDate attribute) {
        return attribute == null ? null : attribute.toString();
    }

    @Override
    public LocalDate convertToEntityAttribute(String dbData) {
        return dbData == null ? null : LocalDate.parse(dbData);
    }
}
