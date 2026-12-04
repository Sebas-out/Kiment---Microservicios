-- =============================================================================
-- Script de Infraestructura (ejecutar con rol DBA / superusuario)
-- Crea el esquema dedicado 'billing' y el usuario tecnico con privilegios minimos.
-- =============================================================================

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'kiments_billing') THEN
        CREATE ROLE kiments_billing LOGIN PASSWORD 'CHANGE_ME_BEFORE_EXECUTING';
    END IF;
END
$$;

CREATE SCHEMA IF NOT EXISTS billing AUTHORIZATION kiments_billing;

REVOKE ALL ON SCHEMA public FROM kiments_billing;
GRANT USAGE, CREATE ON SCHEMA billing TO kiments_billing;

ALTER DEFAULT PRIVILEGES IN SCHEMA billing
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO kiments_billing;

ALTER DEFAULT PRIVILEGES IN SCHEMA billing
    GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO kiments_billing;
