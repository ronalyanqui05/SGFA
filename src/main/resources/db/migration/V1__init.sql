-- Migracion baseline de la Fase 1. Solo prueba que Flyway + Hibernate/JPA
-- funcionan de punta a punta. El modelo de datos completo (instituciones,
-- programas, planes, ciclos, cursos, periodos, estudiantes, trayectorias,
-- registros academicos, usuarios, auditoria, fichas/snapshots, etc.) se
-- implementa en la Fase 2 mediante V2__..., V3__..., etc.

CREATE TABLE app_config (
    config_key   TEXT PRIMARY KEY,
    config_value TEXT,
    updated_at   TEXT NOT NULL DEFAULT (datetime('now'))
);

INSERT INTO app_config (config_key, config_value) VALUES ('schema_version', '1');
INSERT INTO app_config (config_key, config_value) VALUES ('app_name', 'SIGFA');
