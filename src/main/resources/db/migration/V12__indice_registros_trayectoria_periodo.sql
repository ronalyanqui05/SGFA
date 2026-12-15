-- Las notas de una trayectoria en un periodo se consultan en cada pantalla de registro y en cada guardado masivo.
-- Con solo indices por separado (trayectoria / periodo) SQLite puede elegir el de periodo, que casi no filtra y
-- recorre todas las notas del periodo; el compuesto deja la busqueda en unas pocas filas.
CREATE INDEX idx_registros_trayectoria_periodo ON registros_academicos(trayectoria_id, periodo_id);
