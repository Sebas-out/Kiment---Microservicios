-- =============================================================================
-- KIMENTS POS: MS-04 Empresa y Facturacion Electronica
-- Migracion V1: Esquema 'billing', tablas de empresa, configuracion SUNAT,
-- certificados, asignacion por sucursal, series fiscales, comprobantes,
-- resumenes diarios, comunicaciones de baja, outbox e idempotencia.
-- =============================================================================

CREATE SCHEMA IF NOT EXISTS billing;

-- 1. Empresa emisora principal (modelo de empresa unica, sin multitenancy)
CREATE TABLE IF NOT EXISTS billing.companies (
    id UUID PRIMARY KEY,
    singleton_key VARCHAR(20) NOT NULL DEFAULT 'PRIMARY' UNIQUE,
    ruc VARCHAR(11) NOT NULL UNIQUE,
    business_name VARCHAR(200) NOT NULL,
    legal_name VARCHAR(180),
    trade_name VARCHAR(120) NOT NULL,
    email VARCHAR(254) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    fiscal_address VARCHAR(350) NOT NULL,
    department VARCHAR(60) NOT NULL,
    province VARCHAR(60) NOT NULL,
    district VARCHAR(60) NOT NULL,
    ubigeo VARCHAR(6) NOT NULL,
    establishment_code VARCHAR(4) NOT NULL DEFAULT '0000',
    electronic_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    logo_storage_key VARCHAR(300),
    logo_content_type VARCHAR(50),
    logo_checksum_sha256 VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(100) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_companies_ruc CHECK (ruc ~ '^[0-9]{11}$'),
    CONSTRAINT ck_companies_ubigeo CHECK (ubigeo ~ '^[0-9]{6}$'),
    CONSTRAINT ck_companies_est CHECK (establishment_code ~ '^[0-9]{4}$')
);

-- 2. Configuracion SUNAT (ambientes BETA / PRODUCCION y modos SIMULADO / REAL)
CREATE TABLE IF NOT EXISTS billing.sunat_configs (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL UNIQUE REFERENCES billing.companies(id),
    environment VARCHAR(20) NOT NULL DEFAULT 'BETA',
    integration_mode VARCHAR(20) NOT NULL DEFAULT 'SIMULADO',
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    sol_user VARCHAR(60),
    sol_password_encrypted TEXT,
    igv_rate NUMERIC(5, 2) NOT NULL DEFAULT 18.00,
    boleta_dispatch_mode VARCHAR(20) NOT NULL DEFAULT 'INDIVIDUAL',
    bill_url VARCHAR(500),
    consult_url VARCHAR(500),
    client_id VARCHAR(180),
    client_secret_encrypted TEXT,
    token_url VARCHAR(500),
    cpe_url VARCHAR(500),
    production_activated_at TIMESTAMPTZ,
    production_activated_by VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_sunat_env CHECK (environment IN ('BETA', 'PRODUCCION')),
    CONSTRAINT ck_sunat_mode CHECK (integration_mode IN ('SIMULADO', 'REAL')),
    CONSTRAINT ck_sunat_boleta_mode CHECK (boleta_dispatch_mode IN ('INDIVIDUAL', 'RESUMEN_DIARIO')),
    CONSTRAINT ck_sunat_igv CHECK (igv_rate >= 0 AND igv_rate <= 100)
);

-- 3. Certificados digitales (.pfx / .p12) versionados para rotacion segura
CREATE TABLE IF NOT EXISTS billing.digital_certificates (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES billing.companies(id),
    alias VARCHAR(120) NOT NULL,
    original_filename VARCHAR(200) NOT NULL,
    storage_key VARCHAR(300) NOT NULL,
    certificate_password_encrypted TEXT NOT NULL,
    sha256_checksum VARCHAR(64) NOT NULL,
    serial_number VARCHAR(120) NOT NULL,
    subject_dn VARCHAR(500) NOT NULL,
    issuer_dn VARCHAR(500) NOT NULL,
    valid_from TIMESTAMPTZ NOT NULL,
    valid_until TIMESTAMPTZ NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    uploaded_by VARCHAR(100) NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_active_certificate_per_company
    ON billing.digital_certificates (company_id)
    WHERE active = TRUE;

-- 4. Asignacion fiscal por sucursal (branch_id logico, sin FK cross-DB a auth.branches)
CREATE TABLE IF NOT EXISTS billing.branch_fiscal_settings (
    id UUID PRIMARY KEY,
    branch_id UUID NOT NULL UNIQUE,
    company_id UUID NOT NULL REFERENCES billing.companies(id),
    sunat_establishment_code VARCHAR(4) NOT NULL,
    fiscal_address VARCHAR(350),
    ubigeo VARCHAR(6),
    billing_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_branch_sunat_est CHECK (sunat_establishment_code ~ '^[0-9]{4}$'),
    CONSTRAINT ck_branch_ubigeo CHECK (ubigeo IS NULL OR ubigeo ~ '^[0-9]{6}$')
);

-- 5. Series y correlativos fiscales globales por empresa / ambiente / tipo
CREATE TABLE IF NOT EXISTS billing.fiscal_series (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES billing.companies(id),
    environment VARCHAR(20) NOT NULL,
    document_type VARCHAR(20) NOT NULL,
    series_code VARCHAR(4) NOT NULL,
    last_number BIGINT NOT NULL DEFAULT 0,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_series_env CHECK (environment IN ('BETA', 'PRODUCCION')),
    CONSTRAINT ck_series_doc_type CHECK (document_type IN ('FACTURA', 'BOLETA', 'NC_FACTURA', 'NC_BOLETA', 'ND_FACTURA', 'ND_BOLETA')),
    CONSTRAINT ck_series_last_num CHECK (last_number >= 0 AND last_number <= 99999999),
    CONSTRAINT uq_fiscal_series UNIQUE (company_id, environment, document_type, series_code)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_default_active_fiscal_series
    ON billing.fiscal_series (company_id, environment, document_type)
    WHERE is_default = TRUE AND enabled = TRUE;

-- 6. Resumenes diarios de Boletas (RC-YYYYMMDD-#####)
CREATE TABLE IF NOT EXISTS billing.daily_summaries (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES billing.companies(id),
    environment VARCHAR(20) NOT NULL,
    integration_mode VARCHAR(20) NOT NULL,
    summary_code VARCHAR(30) NOT NULL,
    reference_date DATE NOT NULL,
    issue_date DATE NOT NULL,
    daily_sequence INT NOT NULL,
    status VARCHAR(30) NOT NULL,
    sunat_ticket VARCHAR(60),
    sunat_response_code VARCHAR(20),
    sunat_description TEXT,
    xml_storage_key VARCHAR(300),
    xml_sha256 VARCHAR(64),
    zip_storage_key VARCHAR(300),
    zip_sha256 VARCHAR(64),
    cdr_storage_key VARCHAR(300),
    cdr_sha256 VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(100) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_daily_summary_code UNIQUE (company_id, environment, summary_code),
    CONSTRAINT uq_daily_summary_seq UNIQUE (company_id, environment, issue_date, daily_sequence),
    CONSTRAINT ck_summary_status CHECK (status IN ('PENDING', 'PROCESSING', 'TICKET_RECEIVED', 'ACCEPTED', 'REJECTED', 'UNKNOWN'))
);

-- 7. Comunicaciones de Baja (RA-YYYYMMDD-#####)
CREATE TABLE IF NOT EXISTS billing.void_communications (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES billing.companies(id),
    environment VARCHAR(20) NOT NULL,
    integration_mode VARCHAR(20) NOT NULL,
    void_code VARCHAR(30) NOT NULL,
    reference_date DATE NOT NULL,
    issue_date DATE NOT NULL,
    daily_sequence INT NOT NULL,
    reason VARCHAR(200) NOT NULL,
    status VARCHAR(30) NOT NULL,
    sunat_ticket VARCHAR(60),
    sunat_response_code VARCHAR(20),
    sunat_description TEXT,
    xml_storage_key VARCHAR(300),
    xml_sha256 VARCHAR(64),
    zip_storage_key VARCHAR(300),
    zip_sha256 VARCHAR(64),
    cdr_storage_key VARCHAR(300),
    cdr_sha256 VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(100) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_void_code UNIQUE (company_id, environment, void_code),
    CONSTRAINT uq_void_seq UNIQUE (company_id, environment, issue_date, daily_sequence),
    CONSTRAINT ck_void_status CHECK (status IN ('PENDING', 'PROCESSING', 'TICKET_RECEIVED', 'ACCEPTED', 'REJECTED', 'UNKNOWN'))
);

-- 8. Comprobantes Electronicos (Facturas 01 y Boletas 03) con snapshot fiscal inmutable
CREATE TABLE IF NOT EXISTS billing.invoices (
    id UUID PRIMARY KEY,
    sale_id UUID NOT NULL,
    origin_sale_doc_number VARCHAR(50),
    branch_id UUID NOT NULL,
    company_id UUID NOT NULL REFERENCES billing.companies(id),
    issuer_ruc VARCHAR(11) NOT NULL,
    issuer_business_name VARCHAR(200) NOT NULL,
    issuer_trade_name VARCHAR(120) NOT NULL,
    issuer_establishment_code VARCHAR(4) NOT NULL,
    issuer_address VARCHAR(350) NOT NULL,
    issuer_ubigeo VARCHAR(6) NOT NULL,
    environment VARCHAR(20) NOT NULL,
    integration_mode VARCHAR(20) NOT NULL,
    dispatch_mode VARCHAR(20) NOT NULL,
    document_type VARCHAR(20) NOT NULL,
    sunat_doc_type_code VARCHAR(2) NOT NULL,
    series_id UUID NOT NULL REFERENCES billing.fiscal_series(id),
    series_code VARCHAR(4) NOT NULL,
    correlative_number BIGINT NOT NULL,
    full_document_number VARCHAR(16) NOT NULL,
    issue_date DATE NOT NULL,
    issue_time TIME NOT NULL,
    currency_code VARCHAR(3) NOT NULL DEFAULT 'PEN',
    operation_type_code VARCHAR(4) NOT NULL DEFAULT '0101',
    payment_condition VARCHAR(20) NOT NULL DEFAULT 'CONTADO',
    credit_pending_amount NUMERIC(12, 2),
    customer_doc_type_code VARCHAR(2) NOT NULL,
    customer_doc_type VARCHAR(30) NOT NULL,
    customer_doc_number VARCHAR(30),
    customer_name VARCHAR(200) NOT NULL,
    customer_address VARCHAR(350),
    customer_email VARCHAR(254),
    igv_rate NUMERIC(5, 2) NOT NULL,
    taxable_amount NUMERIC(12, 2) NOT NULL,
    exempt_amount NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    unaffected_amount NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    discount_amount NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    igv_amount NUMERIC(12, 2) NOT NULL,
    total_amount NUMERIC(12, 2) NOT NULL,
    amount_in_words VARCHAR(300) NOT NULL,
    status VARCHAR(32) NOT NULL,
    certificate_id UUID REFERENCES billing.digital_certificates(id),
    xml_digest_value VARCHAR(120),
    xml_signature_value TEXT,
    qr_payload TEXT,
    xml_storage_key VARCHAR(300),
    xml_sha256 VARCHAR(64),
    zip_storage_key VARCHAR(300),
    zip_sha256 VARCHAR(64),
    cdr_storage_key VARCHAR(300),
    cdr_sha256 VARCHAR(64),
    sunat_response_code VARCHAR(20),
    sunat_description TEXT,
    sunat_notes TEXT,
    sunat_ticket VARCHAR(60),
    summary_id UUID REFERENCES billing.daily_summaries(id),
    void_id UUID REFERENCES billing.void_communications(id),
    accepted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(100) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_invoice_correlative UNIQUE (company_id, environment, sunat_doc_type_code, series_code, correlative_number),
    CONSTRAINT ck_invoice_env CHECK (environment IN ('BETA', 'PRODUCCION')),
    CONSTRAINT ck_invoice_mode CHECK (integration_mode IN ('SIMULADO', 'REAL')),
    CONSTRAINT ck_invoice_doc CHECK (document_type IN ('FACTURA', 'BOLETA')),
    CONSTRAINT ck_invoice_status CHECK (status IN (
        'PENDING', 'PROCESSING', 'SENT_PENDING_TICKET',
        'ACCEPTED', 'ACCEPTED_WITH_OBSERVATIONS', 'REJECTED', 'UNKNOWN',
        'VOID_PENDING', 'VOIDED'
    ))
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_active_invoice_per_sale
    ON billing.invoices (sale_id)
    WHERE status NOT IN ('REJECTED', 'VOIDED');

CREATE INDEX IF NOT EXISTS ix_invoices_branch_date ON billing.invoices (branch_id, issue_date);
CREATE INDEX IF NOT EXISTS ix_invoices_status ON billing.invoices (status);
CREATE INDEX IF NOT EXISTS ix_invoices_sale ON billing.invoices (sale_id);
CREATE INDEX IF NOT EXISTS ix_invoices_doc_num ON billing.invoices (full_document_number);

-- 9. Lineas de comprobante
CREATE TABLE IF NOT EXISTS billing.invoice_lines (
    id UUID PRIMARY KEY,
    invoice_id UUID NOT NULL REFERENCES billing.invoices(id) ON DELETE CASCADE,
    line_number INT NOT NULL,
    product_id UUID,
    variant_id UUID,
    sku VARCHAR(60) NOT NULL,
    description VARCHAR(300) NOT NULL,
    unit_code VARCHAR(10) NOT NULL DEFAULT 'NIU',
    quantity NUMERIC(12, 3) NOT NULL CHECK (quantity > 0),
    tax_affection_code VARCHAR(2) NOT NULL DEFAULT '10',
    unit_price_incl_igv NUMERIC(12, 4) NOT NULL,
    unit_value_excl_igv NUMERIC(12, 6) NOT NULL,
    line_extension_amount NUMERIC(12, 2) NOT NULL,
    discount_amount NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    igv_amount NUMERIC(12, 2) NOT NULL,
    line_total_amount NUMERIC(12, 2) NOT NULL,
    CONSTRAINT uq_invoice_line_num UNIQUE (invoice_id, line_number)
);

-- 10. Cuotas para ventas al credito
CREATE TABLE IF NOT EXISTS billing.invoice_installments (
    id UUID PRIMARY KEY,
    invoice_id UUID NOT NULL REFERENCES billing.invoices(id) ON DELETE CASCADE,
    installment_number INT NOT NULL,
    code VARCHAR(20) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    due_date DATE NOT NULL,
    CONSTRAINT uq_invoice_installment UNIQUE (invoice_id, installment_number)
);

-- 11. Items vinculados a Resumenes Diarios y Comunicaciones de Baja
CREATE TABLE IF NOT EXISTS billing.daily_summary_items (
    id UUID PRIMARY KEY,
    summary_id UUID NOT NULL REFERENCES billing.daily_summaries(id) ON DELETE CASCADE,
    invoice_id UUID NOT NULL REFERENCES billing.invoices(id),
    line_number INT NOT NULL,
    status_code VARCHAR(2) NOT NULL DEFAULT '1',
    CONSTRAINT uq_summary_item_invoice UNIQUE (summary_id, invoice_id)
);

CREATE TABLE IF NOT EXISTS billing.void_communication_items (
    id UUID PRIMARY KEY,
    void_id UUID NOT NULL REFERENCES billing.void_communications(id) ON DELETE CASCADE,
    invoice_id UUID NOT NULL REFERENCES billing.invoices(id),
    line_number INT NOT NULL,
    reason VARCHAR(200) NOT NULL,
    CONSTRAINT uq_void_item_invoice UNIQUE (void_id, invoice_id)
);

-- 12. Outbox persistente para envios asincronos, polling de tickets y callbacks a MS-03
CREATE TABLE IF NOT EXISTS billing.outbox_jobs (
    id UUID PRIMARY KEY,
    job_type VARCHAR(40) NOT NULL,
    aggregate_type VARCHAR(40) NOT NULL,
    aggregate_id UUID NOT NULL,
    payload_json TEXT,
    status VARCHAR(25) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 6,
    next_run_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    locked_by VARCHAR(100),
    locked_until TIMESTAMPTZ,
    last_error TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_outbox_status CHECK (status IN ('PENDING', 'LOCKED', 'COMPLETED', 'FAILED_PERMANENT'))
);

CREATE INDEX IF NOT EXISTS ix_outbox_poll ON billing.outbox_jobs (status, next_run_at);

-- 13. Registro de idempotencia de endpoints
CREATE TABLE IF NOT EXISTS billing.idempotency_records (
    id UUID PRIMARY KEY,
    idempotency_key VARCHAR(120) NOT NULL,
    operation_name VARCHAR(60) NOT NULL,
    resource_type VARCHAR(60) NOT NULL,
    resource_id VARCHAR(100) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    response_status INT NOT NULL,
    response_body TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_billing_idempotency UNIQUE (idempotency_key, operation_name)
);

-- 14. Log de auditoria fiscal y administrativa (sin secretos)
CREATE TABLE IF NOT EXISTS billing.audit_logs (
    id UUID PRIMARY KEY,
    entity_name VARCHAR(60) NOT NULL,
    entity_id UUID NOT NULL,
    action VARCHAR(50) NOT NULL,
    actor_id VARCHAR(100) NOT NULL,
    correlation_id VARCHAR(100),
    details TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS ix_billing_audit_entity ON billing.audit_logs (entity_name, entity_id);
