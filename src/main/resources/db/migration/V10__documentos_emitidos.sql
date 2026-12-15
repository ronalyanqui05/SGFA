-- Documentos oficiales emitidos desde el Centro de reportes (acta consolidada, orden de merito): igual que las
-- fichas (V8), cada uno recibe un correlativo por tipo y anio ("OM-000001-2026") y su PDF ya renderizado queda
-- guardado en archivo_path como snapshot inmutable: si una nota cambia despues, el documento emitido sigue mostrando
-- lo que firmo la institucion. codigo_verificacion permite comprobar que un papel con ese numero es el emitido.
--
-- created_at/updated_at los escribe siempre la aplicacion (JPA) en ISO-8601; el DEFAULT solo cubre inserciones
-- manuales (ver el comentario de V7 sobre el formato de fecha).
CREATE TABLE documentos_emitidos (
    id                   INTEGER PRIMARY KEY AUTOINCREMENT,
    tipo                 TEXT NOT NULL CHECK (tipo IN ('ACTA', 'ORDEN_MERITO')),
    correlativo          TEXT NOT NULL UNIQUE,
    numero_secuencial    INTEGER NOT NULL,
    anio                 INTEGER NOT NULL,
    titulo               TEXT NOT NULL,
    descripcion          TEXT,
    codigo_verificacion  TEXT NOT NULL,
    archivo_path         TEXT NOT NULL,
    usuario_id           INTEGER REFERENCES usuarios(id),
    fecha_emision        TEXT NOT NULL,
    estado               TEXT NOT NULL DEFAULT 'EMITIDO' CHECK (estado IN ('EMITIDO', 'ANULADO')),
    observacion          TEXT,
    created_at           TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    updated_at           TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    UNIQUE (tipo, anio, numero_secuencial)
);
CREATE INDEX idx_documentos_emitidos_tipo_anio ON documentos_emitidos(tipo, anio);
