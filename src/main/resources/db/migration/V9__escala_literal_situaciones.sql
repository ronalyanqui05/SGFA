-- Ajuste: escala literal de logro (Destacado/Logrado/En proceso/Inicio/
-- Previo al inicio), segun el rango de la nota 0-20 (ver
-- pe.edu.sigfa.nota.service.EscalaLiteral). Registro de notas la asigna
-- sola apenas se tipea la nota -- no reemplaza el catalogo existente
-- (Aprobado/Desaprobado/Pendiente/Convalidado/Retirado/Recuperacion, V5),
-- que sigue sirviendo para estados administrativos que no dependen de un
-- puntaje (p.ej. un curso convalidado o un estudiante retirado de el).
--
-- created_at/updated_at se fijan explicitos en formato ISO-8601
-- ("...THH:MM:SSZ") en vez de dejar el DEFAULT datetime('now') de SQLite
-- ("...HH:MM:SS" con espacio, sin 'Z'): V7 ya tuvo que corregir ese mismo
-- desajuste para las filas sembradas en V5 porque InstantStringConverter
-- usa Instant.parse(), que exige el formato ISO-8601 estricto.
INSERT INTO situaciones_academicas (codigo, nombre, cuenta_para_promedio, created_at, updated_at) VALUES
    ('DESTACADO',     'Destacado',        1, strftime('%Y-%m-%dT%H:%M:%SZ', 'now'), strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    ('LOGRADO',       'Logrado',          1, strftime('%Y-%m-%dT%H:%M:%SZ', 'now'), strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    ('PROCESO',       'En proceso',       1, strftime('%Y-%m-%dT%H:%M:%SZ', 'now'), strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    ('INICIO',        'Inicio',           1, strftime('%Y-%m-%dT%H:%M:%SZ', 'now'), strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    ('PREVIO_INICIO', 'Previo al inicio', 1, strftime('%Y-%m-%dT%H:%M:%SZ', 'now'), strftime('%Y-%m-%dT%H:%M:%SZ', 'now'));
