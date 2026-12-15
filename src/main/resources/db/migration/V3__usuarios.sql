-- Fase 2: tabla de usuarios (estructura). El login, hashing de contrasenas
-- y creacion segura del usuario administrador inicial son de la Fase 3;
-- esta tabla se crea ahora porque registros_academicos y auditoria (mas
-- adelante en esta misma fase) necesitan poder referenciar un usuario.

CREATE TABLE usuarios (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    username      TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    nombres       TEXT NOT NULL,
    rol           TEXT NOT NULL CHECK (rol IN ('ADMIN', 'OPERADOR')),
    activo        INTEGER NOT NULL DEFAULT 1,
    created_at    TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at    TEXT NOT NULL DEFAULT (datetime('now'))
);
