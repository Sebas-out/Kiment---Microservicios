-- =============================================================================
-- KIMENTS POS: MS-03 Ventas y Clientes
-- Migración V3: Normalización de teléfonos/documentos, ordenación natural en
-- español y restricciones parciales contra duplicados concurrentes.
--
-- NOTA DE SEGURIDAD SOBRE DATOS EXISTENTES:
-- Esta migración NO elimina ni fusiona registros duplicados existentes.
-- Si existen clientes activos duplicados (por teléfono rápido o por documento
-- normalizado), PostgreSQL abortará la creación de los índices únicos hasta que
-- un administrador resuelva los conflictos siguiendo el procedimiento documentado.
-- =============================================================================

-- 1. Columna phone_normalized para matching consistente de teléfonos
ALTER TABLE sales.customers
    ADD COLUMN IF NOT EXISTS phone_normalized VARCHAR(30);

UPDATE sales.customers
SET phone_normalized = CASE
    WHEN phone IS NULL OR BTRIM(phone) = '' THEN NULL
    WHEN length(regexp_replace(phone, '[^0-9]', '', 'g')) = 11
         AND left(regexp_replace(phone, '[^0-9]', '', 'g'), 3) = '519'
        THEN substr(regexp_replace(phone, '[^0-9]', '', 'g'), 3)
    WHEN length(regexp_replace(phone, '[^0-9]', '', 'g')) = 0 THEN NULL
    ELSE regexp_replace(phone, '[^0-9]', '', 'g')
END;

CREATE INDEX IF NOT EXISTS idx_customers_phone_normalized
    ON sales.customers (phone_normalized);

-- 2. Función determinista e inmutable para ordenación natural en español
--    (case-insensitive, coherente con tildes/ñ, números por valor numérico)
CREATE OR REPLACE FUNCTION sales.customer_natural_sort_key(input TEXT)
RETURNS TEXT
LANGUAGE plpgsql
IMMUTABLE
AS $$
DECLARE
    cleaned TEXT;
    len INT;
    i INT := 1;
    ch TEXT;
    num_buf TEXT := '';
    out_buf TEXT := '';
BEGIN
    IF input IS NULL THEN
        RETURN '';
    END IF;

    cleaned := lower(btrim(input));
    len := char_length(cleaned);

    WHILE i <= len LOOP
        ch := substr(cleaned, i, 1);
        IF ch >= '0' AND ch <= '9' THEN
            num_buf := num_buf || ch;
        ELSE
            IF num_buf <> '' THEN
                IF char_length(num_buf) <= 20 THEN
                    out_buf := out_buf || '1' || lpad(num_buf, 20, '0');
                ELSE
                    out_buf := out_buf || '1' || repeat('9', 20) || num_buf;
                END IF;
                num_buf := '';
            END IF;

            out_buf := out_buf || CASE ch
                WHEN 'a' THEN '201' WHEN 'á' THEN '201' WHEN 'à' THEN '201' WHEN 'ä' THEN '201' WHEN 'â' THEN '201' WHEN 'ã' THEN '201'
                WHEN 'b' THEN '202'
                WHEN 'c' THEN '203'
                WHEN 'd' THEN '204'
                WHEN 'e' THEN '205' WHEN 'é' THEN '205' WHEN 'è' THEN '205' WHEN 'ë' THEN '205' WHEN 'ê' THEN '205'
                WHEN 'f' THEN '206'
                WHEN 'g' THEN '207'
                WHEN 'h' THEN '208'
                WHEN 'i' THEN '209' WHEN 'í' THEN '209' WHEN 'ì' THEN '209' WHEN 'ï' THEN '209' WHEN 'î' THEN '209'
                WHEN 'j' THEN '210'
                WHEN 'k' THEN '211'
                WHEN 'l' THEN '212'
                WHEN 'm' THEN '213'
                WHEN 'n' THEN '214'
                WHEN 'ñ' THEN '215'
                WHEN 'o' THEN '216' WHEN 'ó' THEN '216' WHEN 'ò' THEN '216' WHEN 'ö' THEN '216' WHEN 'ô' THEN '216' WHEN 'õ' THEN '216'
                WHEN 'p' THEN '217'
                WHEN 'q' THEN '218'
                WHEN 'r' THEN '219'
                WHEN 's' THEN '220'
                WHEN 't' THEN '221'
                WHEN 'u' THEN '222' WHEN 'ú' THEN '222' WHEN 'ù' THEN '222' WHEN 'ü' THEN '222' WHEN 'û' THEN '222'
                WHEN 'v' THEN '223'
                WHEN 'w' THEN '224'
                WHEN 'x' THEN '225'
                WHEN 'y' THEN '226'
                WHEN 'z' THEN '227'
                WHEN ' ' THEN '000'
                WHEN '-' THEN '001'
                WHEN '.' THEN '002'
                ELSE '3' || lpad(to_hex(ascii(ch)), 4, '0')
            END;
        END IF;
        i := i + 1;
    END LOOP;

    IF num_buf <> '' THEN
        IF char_length(num_buf) <= 20 THEN
            out_buf := out_buf || '1' || lpad(num_buf, 20, '0');
        ELSE
            out_buf := out_buf || '1' || repeat('9', 20) || num_buf;
        END IF;
    END IF;

    RETURN out_buf;
END;
$$;

-- 3. Índice único parcial por tipo y número de documento normalizado
--    (excluye eliminados, SIN_DOCUMENTO y números nulos/vacíos)
DROP INDEX IF EXISTS sales.idx_customers_doc;

CREATE UNIQUE INDEX IF NOT EXISTS uq_customers_doc_normalized
    ON sales.customers (document_type, UPPER(BTRIM(document_number)))
    WHERE deleted_at IS NULL
      AND document_type <> 'SIN_DOCUMENTO'
      AND document_number IS NOT NULL
      AND BTRIM(document_number) <> '';

-- 4. Índice único parcial para clientes rápidos activos (sin documento, no genéricos)
--    Evita duplicados por concurrencia sin imponer unicidad global de teléfono
--    para clientes identificados con documentos distintos.
CREATE UNIQUE INDEX IF NOT EXISTS uq_customers_quick_phone
    ON sales.customers (phone_normalized)
    WHERE deleted_at IS NULL
      AND is_generic = FALSE
      AND enabled = TRUE
      AND document_type = 'SIN_DOCUMENTO'
      AND (document_number IS NULL OR BTRIM(document_number) = '')
      AND phone_normalized IS NOT NULL
      AND phone_normalized <> '';
