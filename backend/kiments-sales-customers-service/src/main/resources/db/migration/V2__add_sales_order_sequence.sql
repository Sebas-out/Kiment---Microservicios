-- =============================================================================
-- KIMENTS POS: MS-03 Ventas y Clientes
-- Migración V2: Secuencia global y número de pedido corto (order_sequence)
-- =============================================================================

-- 1. Secuencia global independiente de sucursales y series de comprobantes
CREATE SEQUENCE IF NOT EXISTS sales.sales_order_sequence_seq
    AS BIGINT
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

-- 2. Columna order_sequence en ventas (nullable temporalmente para backfill)
ALTER TABLE sales.sales
    ADD COLUMN IF NOT EXISTS order_sequence BIGINT;

-- 3. Backfill determinista para ventas existentes ordenado por created_at ASC, id ASC
WITH max_seq AS (
    SELECT COALESCE(MAX(order_sequence), 0) AS base_val
    FROM sales.sales
),
ordered_sales AS (
    SELECT id, ROW_NUMBER() OVER (ORDER BY created_at ASC, id ASC) AS rn
    FROM sales.sales
    WHERE order_sequence IS NULL
)
UPDATE sales.sales s
SET order_sequence = m.base_val + o.rn
FROM ordered_sales o, max_seq m
WHERE s.id = o.id;

-- 4. Posicionar secuencia en el siguiente valor libre (seguro incluso si la tabla está vacía)
SELECT setval(
    'sales.sales_order_sequence_seq',
    COALESCE((SELECT MAX(order_sequence) FROM sales.sales), 0) + 1,
    FALSE
);

-- 5. Aplicar NOT NULL y restricción UNIQUE
ALTER TABLE sales.sales
    ALTER COLUMN order_sequence SET NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'uq_sales_order_sequence'
          AND connamespace = 'sales'::regnamespace
    ) THEN
        ALTER TABLE sales.sales
            ADD CONSTRAINT uq_sales_order_sequence UNIQUE (order_sequence);
    END IF;
END $$;
