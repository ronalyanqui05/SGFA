-- Fase 8: las filas sembradas de situaciones_academicas (V5) se insertaron
-- solo con columnas explicitas (codigo, nombre, cuenta_para_promedio), asi
-- que created_at/updated_at quedaron con el DEFAULT datetime('now') de
-- SQLite: formato "YYYY-MM-DD HH:MM:SS" (separador espacio, sin 'Z'). Esta
-- es la primera vez que una entidad JPA lee esas columnas -- el resto de
-- la app siempre escribe created_at/updated_at desde BaseEntity, en
-- Instant ISO-8601 ("...THH:MM:SS...Z"), asi que nadie habia notado el
-- desajuste hasta ahora. InstantStringConverter usa Instant.parse(), que
-- exige el formato ISO-8601 estricto -- por eso se normaliza aqui.
UPDATE situaciones_academicas
SET created_at = replace(created_at, ' ', 'T') || 'Z',
    updated_at = replace(updated_at, ' ', 'T') || 'Z'
WHERE created_at NOT LIKE '%T%';
