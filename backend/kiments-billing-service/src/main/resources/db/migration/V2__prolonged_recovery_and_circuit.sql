-- =============================================================================
-- KIMENTS POS: MS-04 Facturacion Electronica
-- Migracion V2: Recuperacion prolongada (>=24h), clasificacion de fallos,
-- circuito por ambiente/destino y plazos normativos SUNAT diferenciados.
-- =============================================================================

ALTER TABLE billing.outbox_jobs
    ADD COLUMN IF NOT EXISTS recovery_phase VARCHAR(30) NOT NULL DEFAULT 'INITIAL',
    ADD COLUMN IF NOT EXISTS transmission_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS reconciliation_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS recovery_batches INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_attempt_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS last_failure_category VARCHAR(40),
    ADD COLUMN IF NOT EXISTS last_error_code VARCHAR(40),
    ADD COLUMN IF NOT EXISTS requires_attention BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS alert_level VARCHAR(20) NOT NULL DEFAULT 'NONE',
    ADD COLUMN IF NOT EXISTS priority INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS deadline_at TIMESTAMPTZ;

ALTER TABLE billing.outbox_jobs DROP CONSTRAINT IF EXISTS ck_outbox_status;
ALTER TABLE billing.outbox_jobs
    ADD CONSTRAINT ck_outbox_status
        CHECK (status IN ('PENDING', 'LOCKED', 'COMPLETED', 'FAILED_PERMANENT', 'PAUSED_ATTENTION'));

CREATE INDEX IF NOT EXISTS ix_outbox_priority_poll
    ON billing.outbox_jobs (status, priority DESC, next_run_at ASC);

ALTER TABLE billing.invoices
    ADD COLUMN IF NOT EXISTS last_failure_category VARCHAR(40),
    ADD COLUMN IF NOT EXISTS requires_attention BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS fiscal_deadline_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS next_recovery_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS ix_invoices_attention
    ON billing.invoices (requires_attention, status);

CREATE TABLE IF NOT EXISTS billing.sunat_circuit_states (
    circuit_key VARCHAR(40) PRIMARY KEY,
    environment VARCHAR(20) NOT NULL,
    endpoint_kind VARCHAR(20) NOT NULL,
    state VARCHAR(20) NOT NULL DEFAULT 'CLOSED',
    consecutive_failures INT NOT NULL DEFAULT 0,
    opened_at TIMESTAMPTZ,
    next_probe_at TIMESTAMPTZ,
    half_open_in_flight BOOLEAN NOT NULL DEFAULT FALSE,
    half_open_successes INT NOT NULL DEFAULT 0,
    last_failure_code VARCHAR(40),
    last_failure_detail VARCHAR(300),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_circuit_env CHECK (environment IN ('BETA', 'PRODUCCION')),
    CONSTRAINT ck_circuit_kind CHECK (endpoint_kind IN ('BILL', 'CONSULT')),
    CONSTRAINT ck_circuit_state CHECK (state IN ('CLOSED', 'OPEN', 'HALF_OPEN'))
);
