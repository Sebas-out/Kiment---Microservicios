-- =============================================================================
-- KIMENTS POS: MS-03 Ventas y Clientes
-- Migración V1: Creación de esquema 'sales' y modelo relacional
-- =============================================================================

CREATE SCHEMA IF NOT EXISTS sales;

-- 1. Tabla: Clientes
CREATE TABLE IF NOT EXISTS sales.customers (
    id UUID PRIMARY KEY,
    name VARCHAR(180) NOT NULL,
    document_type VARCHAR(30) NOT NULL CHECK (document_type IN ('SIN_DOCUMENTO', 'DNI', 'RUC', 'CE', 'PASAPORTE')),
    document_number VARCHAR(30),
    phone VARCHAR(30),
    email VARCHAR(254),
    address VARCHAR(300),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    is_generic BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(100),
    updated_by VARCHAR(100),
    deleted_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0
);

-- Índices y restricciones de clientes
CREATE UNIQUE INDEX IF NOT EXISTS idx_customers_doc 
    ON sales.customers (document_type, document_number) 
    WHERE document_number IS NOT NULL AND document_number <> '' AND deleted_at IS NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_customers_generic 
    ON sales.customers (is_generic) 
    WHERE is_generic = TRUE AND deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_customers_name ON sales.customers (name);
CREATE INDEX IF NOT EXISTS idx_customers_phone ON sales.customers (phone);

-- 2. Tabla: Métodos de Pago
CREATE TABLE IF NOT EXISTS sales.payment_methods (
    id UUID PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(300),
    kind VARCHAR(30) NOT NULL CHECK (kind IN ('CASH', 'TRANSFER', 'DIGITAL_WALLET', 'CARD', 'OTHER')),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

-- 3. Tabla: Cuentas por Método de Pago
CREATE TABLE IF NOT EXISTS sales.payment_method_accounts (
    id UUID PRIMARY KEY,
    payment_method_id UUID NOT NULL REFERENCES sales.payment_methods(id) ON DELETE CASCADE,
    label VARCHAR(100) NOT NULL,
    account_number VARCHAR(100) NOT NULL,
    holder VARCHAR(150),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

-- 4. Tabla: Configuración de Métodos de Pago por Sucursal
CREATE TABLE IF NOT EXISTS sales.branch_payment_method_settings (
    id UUID PRIMARY KEY,
    branch_id UUID NOT NULL,
    payment_method_id UUID NOT NULL REFERENCES sales.payment_methods(id) ON DELETE CASCADE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    require_operation_code BOOLEAN NOT NULL DEFAULT FALSE,
    require_operation_date BOOLEAN NOT NULL DEFAULT FALSE,
    require_operation_time BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_branch_payment_setting UNIQUE (branch_id, payment_method_id)
);

-- 5. Tabla: Series y Correlativos Comerciales
CREATE TABLE IF NOT EXISTS sales.document_series (
    id UUID PRIMARY KEY,
    document_type VARCHAR(30) NOT NULL CHECK (document_type IN ('NOTA_DE_VENTA', 'COTIZACION')),
    series_code VARCHAR(20) NOT NULL,
    last_number BIGINT NOT NULL DEFAULT 0 CHECK (last_number >= 0),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_series_type_code UNIQUE (document_type, series_code)
);

-- 6. Tabla: Ventas Comerciales
CREATE TABLE IF NOT EXISTS sales.sales (
    id UUID PRIMARY KEY,
    order_number VARCHAR(50) NOT NULL UNIQUE,
    series_code VARCHAR(20),
    document_number VARCHAR(50),
    document_type VARCHAR(30) NOT NULL CHECK (document_type IN ('NOTA_DE_VENTA', 'BOLETA', 'FACTURA')),
    commercial_status VARCHAR(30) NOT NULL CHECK (commercial_status IN ('DRAFT', 'CONFIRMING', 'CONFIRMED', 'CANCELLED')),
    internal_document_status VARCHAR(30) NOT NULL CHECK (internal_document_status IN ('NONE', 'EMITTED', 'ANNULLED')),
    fiscal_status VARCHAR(30) NOT NULL CHECK (fiscal_status IN ('NOT_APPLICABLE', 'PENDING_BILLING', 'EMITTED', 'REJECTED')),
    inventory_status VARCHAR(30) NOT NULL CHECK (inventory_status IN ('PENDING', 'DEDUCTED', 'FAILED', 'RETURNED')),
    branch_id UUID NOT NULL,
    branch_name_snapshot VARCHAR(120) NOT NULL,
    seller_id UUID NOT NULL,
    seller_name_snapshot VARCHAR(160) NOT NULL,
    customer_id UUID NOT NULL REFERENCES sales.customers(id),
    customer_name_snapshot VARCHAR(180) NOT NULL,
    customer_doc_type_snapshot VARCHAR(30) NOT NULL,
    customer_doc_num_snapshot VARCHAR(30),
    customer_address_snapshot VARCHAR(300),
    customer_phone_snapshot VARCHAR(30),
    customer_email_snapshot VARCHAR(254),
    subtotal NUMERIC(12, 2) NOT NULL CHECK (subtotal >= 0),
    discount_type VARCHAR(20) NOT NULL CHECK (discount_type IN ('NONE', 'PERCENT', 'FIXED')),
    discount_value NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (discount_value >= 0),
    discount_amount NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    total NUMERIC(12, 2) NOT NULL CHECK (total >= 0),
    observations VARCHAR(1000),
    cancel_reason VARCHAR(500),
    cancelled_at TIMESTAMPTZ,
    cancelled_by VARCHAR(100),
    quotation_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_sales_doc_number 
    ON sales.sales (document_type, series_code, document_number) 
    WHERE series_code IS NOT NULL AND document_number IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_sales_branch_created ON sales.sales (branch_id, created_at);
CREATE INDEX IF NOT EXISTS idx_sales_seller ON sales.sales (seller_id);
CREATE INDEX IF NOT EXISTS idx_sales_customer ON sales.sales (customer_id);
CREATE INDEX IF NOT EXISTS idx_sales_status ON sales.sales (commercial_status);
CREATE INDEX IF NOT EXISTS idx_sales_created ON sales.sales (created_at);

-- 7. Tabla: Líneas / Items de Venta
CREATE TABLE IF NOT EXISTS sales.sale_items (
    id UUID PRIMARY KEY,
    sale_id UUID NOT NULL REFERENCES sales.sales(id) ON DELETE CASCADE,
    line_number INT NOT NULL,
    product_id UUID NOT NULL,
    variant_id UUID NOT NULL,
    product_name_snapshot VARCHAR(180) NOT NULL,
    sku_snapshot VARCHAR(60) NOT NULL,
    color_name_snapshot VARCHAR(60) NOT NULL,
    size_name_snapshot VARCHAR(60) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    price_type VARCHAR(20) NOT NULL CHECK (price_type IN ('REGULAR', 'WHOLESALE')),
    unit_price NUMERIC(12, 2) NOT NULL CHECK (unit_price >= 0),
    subtotal NUMERIC(12, 2) NOT NULL CHECK (subtotal >= 0),
    discount_amount NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    total NUMERIC(12, 2) NOT NULL CHECK (total >= 0),
    CONSTRAINT uq_sale_item_line UNIQUE (sale_id, line_number)
);

-- 8. Tabla: Pagos de Venta
CREATE TABLE IF NOT EXISTS sales.sale_payments (
    id UUID PRIMARY KEY,
    sale_id UUID NOT NULL REFERENCES sales.sales(id) ON DELETE CASCADE,
    payment_method_id UUID NOT NULL REFERENCES sales.payment_methods(id),
    payment_method_code_snapshot VARCHAR(40) NOT NULL,
    payment_method_name_snapshot VARCHAR(100) NOT NULL,
    payment_method_kind_snapshot VARCHAR(30) NOT NULL,
    account_reference_snapshot VARCHAR(120),
    amount_applied NUMERIC(12, 2) NOT NULL CHECK (amount_applied > 0),
    cash_received NUMERIC(12, 2) CHECK (cash_received >= 0),
    change_given NUMERIC(12, 2) CHECK (change_given >= 0),
    operation_code VARCHAR(100),
    operation_date DATE,
    operation_time TIME,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

-- 9. Tabla: Correcciones de Pago Auditadas
CREATE TABLE IF NOT EXISTS sales.sale_payment_corrections (
    id UUID PRIMARY KEY,
    sale_id UUID NOT NULL REFERENCES sales.sales(id) ON DELETE CASCADE,
    sale_payment_id UUID NOT NULL REFERENCES sales.sale_payments(id),
    reason VARCHAR(500) NOT NULL,
    old_payment_method_code VARCHAR(40) NOT NULL,
    new_payment_method_code VARCHAR(40) NOT NULL,
    old_amount NUMERIC(12, 2) NOT NULL,
    new_amount NUMERIC(12, 2) NOT NULL,
    old_operation_code VARCHAR(100),
    new_operation_code VARCHAR(100),
    authorized_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 10. Tabla: Cotizaciones
CREATE TABLE IF NOT EXISTS sales.quotations (
    id UUID PRIMARY KEY,
    quotation_number VARCHAR(50) NOT NULL UNIQUE,
    series_code VARCHAR(20) NOT NULL,
    customer_id UUID NOT NULL REFERENCES sales.customers(id),
    customer_name_snapshot VARCHAR(180) NOT NULL,
    customer_doc_type_snapshot VARCHAR(30) NOT NULL,
    customer_doc_num_snapshot VARCHAR(30),
    customer_phone_snapshot VARCHAR(30),
    customer_email_snapshot VARCHAR(254),
    customer_address_snapshot VARCHAR(300),
    branch_id UUID NOT NULL,
    branch_name_snapshot VARCHAR(120) NOT NULL,
    seller_id UUID NOT NULL,
    seller_name_snapshot VARCHAR(160) NOT NULL,
    subtotal NUMERIC(12, 2) NOT NULL CHECK (subtotal >= 0),
    discount_amount NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    total NUMERIC(12, 2) NOT NULL CHECK (total >= 0),
    status VARCHAR(30) NOT NULL CHECK (status IN ('ACTIVE', 'CONVERTED', 'EXPIRED', 'CANCELLED')),
    observations VARCHAR(1500),
    converted_sale_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_quotations_customer ON sales.quotations (customer_id);
CREATE INDEX IF NOT EXISTS idx_quotations_branch ON sales.quotations (branch_id);
CREATE INDEX IF NOT EXISTS idx_quotations_status ON sales.quotations (status);
CREATE INDEX IF NOT EXISTS idx_quotations_created ON sales.quotations (created_at);

-- 11. Tabla: Items de Cotización
CREATE TABLE IF NOT EXISTS sales.quotation_items (
    id UUID PRIMARY KEY,
    quotation_id UUID NOT NULL REFERENCES sales.quotations(id) ON DELETE CASCADE,
    line_number INT NOT NULL,
    product_id UUID NOT NULL,
    variant_id UUID NOT NULL,
    product_name_snapshot VARCHAR(180) NOT NULL,
    sku_snapshot VARCHAR(60) NOT NULL,
    color_name_snapshot VARCHAR(60) NOT NULL,
    size_name_snapshot VARCHAR(60) NOT NULL,
    image_url_snapshot VARCHAR(500),
    quantity INT NOT NULL CHECK (quantity > 0),
    price_type VARCHAR(20) NOT NULL CHECK (price_type IN ('REGULAR', 'WHOLESALE')),
    unit_price NUMERIC(12, 2) NOT NULL CHECK (unit_price >= 0),
    subtotal NUMERIC(12, 2) NOT NULL CHECK (subtotal >= 0),
    CONSTRAINT uq_quotation_item_line UNIQUE (quotation_id, line_number)
);

-- 12. Tabla: Operaciones Distribuidas de Venta (Trazabilidad y Recuperación)
CREATE TABLE IF NOT EXISTS sales.sale_operations (
    id UUID PRIMARY KEY,
    sale_id UUID NOT NULL REFERENCES sales.sales(id) ON DELETE CASCADE,
    operation_type VARCHAR(40) NOT NULL CHECK (operation_type IN ('INVENTORY_DEDUCT', 'INVENTORY_RETURN', 'BILLING_EMIT', 'SALE_CONFIRM', 'SALE_CANCEL')),
    target_service VARCHAR(40) NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'UNCERTAIN')),
    request_payload TEXT,
    response_payload TEXT,
    error_message TEXT,
    retry_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_sale_operations_sale ON sales.sale_operations (sale_id);
CREATE INDEX IF NOT EXISTS idx_sale_operations_key ON sales.sale_operations (idempotency_key);

-- 13. Tabla: Registro de Idempotencia de Endpoints
CREATE TABLE IF NOT EXISTS sales.idempotency_records (
    id UUID PRIMARY KEY,
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    resource_type VARCHAR(60) NOT NULL,
    resource_id VARCHAR(100),
    request_hash VARCHAR(64) NOT NULL,
    response_status INT NOT NULL,
    response_body TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 14. Tabla: Log de Auditoría Administrativa
CREATE TABLE IF NOT EXISTS sales.audit_log (
    id UUID PRIMARY KEY,
    entity_name VARCHAR(60) NOT NULL,
    entity_id UUID NOT NULL,
    action VARCHAR(40) NOT NULL,
    performed_by VARCHAR(100) NOT NULL,
    details TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_audit_log_entity ON sales.audit_log (entity_name, entity_id);

-- =============================================================================
-- SEED DATA INICIAL
-- =============================================================================

-- Cliente Genérico del Sistema (Inmutable)
INSERT INTO sales.customers (
    id, name, document_type, document_number, phone, email, address, enabled, is_generic, created_at, updated_at, created_by
) VALUES (
    '00000000-0000-0000-0000-000000000001',
    'Cliente Genérico',
    'SIN_DOCUMENTO',
    NULL,
    NULL,
    NULL,
    NULL,
    TRUE,
    TRUE,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP,
    'SYSTEM'
) ON CONFLICT (id) DO NOTHING;

-- Métodos de Pago Iniciales
INSERT INTO sales.payment_methods (id, code, name, description, kind, enabled, created_at, updated_at)
VALUES 
    ('11111111-1111-1111-1111-111111111101', 'EFECTIVO', 'Efectivo', 'Pago en caja en moneda nacional', 'CASH', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('11111111-1111-1111-1111-111111111102', 'YAPE', 'Yape', 'Billetera digital Yape (QR o número)', 'DIGITAL_WALLET', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('11111111-1111-1111-1111-111111111103', 'PLIN', 'Plin', 'Billetera digital Plin (QR o número)', 'DIGITAL_WALLET', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('11111111-1111-1111-1111-111111111104', 'TRANSFERENCIA', 'Transferencia Bancaria', 'Transferencia a cuentas corrientes de la empresa', 'TRANSFER', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('11111111-1111-1111-1111-111111111105', 'TARJETA', 'Tarjeta Débito/Crédito', 'Cobro mediante terminal POS de tarjeta', 'CARD', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (code) DO NOTHING;

-- Series Comerciales Iniciales
INSERT INTO sales.document_series (id, document_type, series_code, last_number, enabled, created_at, updated_at)
VALUES 
    ('22222222-2222-2222-2222-222222222201', 'NOTA_DE_VENTA', 'NV01', 0, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('22222222-2222-2222-2222-222222222202', 'COTIZACION', 'COT01', 0, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (document_type, series_code) DO NOTHING;
