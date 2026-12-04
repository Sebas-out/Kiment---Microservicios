-- ============================================================
-- V3: Restricciones de unicidad para operaciones de venta e idempotencia
-- ============================================================

-- 1. Evitar doble descuento para una misma venta en stock_operations
CREATE UNIQUE INDEX IF NOT EXISTS uq_stock_operations_sale_out
ON catalog_inventory.stock_operations (reference_id)
WHERE reference_type = 'SALE' AND type = 'SALE_OUT';

-- 2. Evitar doble devolución para una misma venta en stock_operations
CREATE UNIQUE INDEX IF NOT EXISTS uq_stock_operations_sale_return
ON catalog_inventory.stock_operations (reference_id)
WHERE reference_type = 'SALE' AND type = 'SALE_RETURN';

-- 3. Índice para búsqueda rápida por tipo y referencia
CREATE INDEX IF NOT EXISTS ix_stock_operations_ref
ON catalog_inventory.stock_operations (reference_type, reference_id);

-- 4. Índice único para búsqueda rápida por clave de idempotencia y endpoint
CREATE UNIQUE INDEX IF NOT EXISTS uq_idempotency_key_endpoint
ON catalog_inventory.idempotency_records (idempotency_key, endpoint);
