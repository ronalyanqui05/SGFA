-- Fase 12: historial de fichas generadas, con correlativo numerado y
-- snapshot inmutable. El "snapshot" es el PDF ya renderizado guardado en
-- archivo_path: como nunca se vuelve a generar a partir de datos en vivo,
-- si una nota cambia despues, la ficha ya emitida sigue mostrando el
-- valor que tenia al momento de confirmarse (seccion 18 del pedido
-- original) sin necesidad de una tabla de snapshot de datos aparte --
-- el documento renderizado en si mismo es la representacion historica.
--
-- numero_secuencial + anio quedan separados de correlativo (el texto
-- formateado "000001-2026") para poder calcular "el siguiente numero de
-- este anio" con un MAX numerico simple, sin parsear el texto.
CREATE TABLE fichas_generadas (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    correlativo        TEXT NOT NULL UNIQUE,
    numero_secuencial  INTEGER NOT NULL,
    anio               INTEGER NOT NULL,
    trayectoria_id     INTEGER NOT NULL REFERENCES trayectorias_academicas(id),
    archivo_path       TEXT NOT NULL,
    usuario_id         INTEGER REFERENCES usuarios(id),
    fecha_generacion   TEXT NOT NULL DEFAULT (datetime('now')),
    estado             TEXT NOT NULL DEFAULT 'GENERADA' CHECK (estado IN ('GENERADA', 'ANULADA')),
    observacion        TEXT,
    created_at         TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at         TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE (anio, numero_secuencial)
);
CREATE INDEX idx_fichas_generadas_trayectoria ON fichas_generadas(trayectoria_id);
CREATE INDEX idx_fichas_generadas_anio ON fichas_generadas(anio);
