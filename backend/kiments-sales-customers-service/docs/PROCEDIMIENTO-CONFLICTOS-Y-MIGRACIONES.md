# Procedimiento de Detección de Conflictos, Migraciones Flyway (V2/V3) y Datos Históricos

---

## 1. Nuevas Migraciones Flyway

1. **`V2__add_sales_order_sequence.sql`**
   * Crea la secuencia global `sales.sales_order_sequence_seq` (`BIGINT`, inicio en `1`).
   * Añade la columna `order_sequence BIGINT` a `sales.sales`.
   * Completa todas las ventas existentes de forma determinista ordenadas por `(created_at ASC, id ASC)`.
   * Posiciona la secuencia en `COALESCE(MAX(order_sequence), 0) + 1`.
   * Aplica `NOT NULL` y `CONSTRAINT uq_sales_order_sequence UNIQUE (order_sequence)`.
   * **Compatibilidad:** Esta migración es segura sobre datos existentes sin conflictos previos.

2. **`V3__customer_normalization_sort_and_constraints.sql`**
   * Añade `phone_normalized VARCHAR(30)` y realiza el backfill no destructivo desde `phone`.
   * Crea la función inmutable `sales.customer_natural_sort_key(TEXT)` en PL/pgSQL para ordenación natural en español (sin superusuario ni extensiones externas).
   * Reemplaza `idx_customers_doc` por `uq_customers_doc_normalized` sobre `(document_type, UPPER(BTRIM(document_number)))` excluyendo `deleted_at IS NOT NULL`, `SIN_DOCUMENTO` y vacíos.
   * Crea `uq_customers_quick_phone` sobre `(phone_normalized)` únicamente para clientes rápidos activos no eliminados (`deleted_at IS NULL AND is_generic = FALSE AND enabled = TRUE AND document_type = 'SIN_DOCUMENTO' AND (document_number IS NULL OR BTRIM(document_number) = '')`).

> **Importante:** Por seguridad e integridad histórica, `V3` **NO** borra ni fusiona automáticamente registros existentes. Si en la base de datos ya existen dos clientes rápidos activos con el mismo teléfono (como `"CLIENTE 940171614"`), PostgreSQL rechazará la creación de `uq_customers_quick_phone` hasta que un administrador resuelva el conflicto.

---

## 2. Consultas SQL de Detección de Conflictos (Solo Lectura)

Ejecute estas consultas en `psql` o su cliente PostgreSQL antes (o en caso de bloqueo) de aplicar `V3`:

### 2.1. Detectar clientes rápidos activos duplicados por teléfono normalizado
```sql
WITH normalized AS (
    SELECT
        id,
        name,
        document_type,
        document_number,
        phone,
        CASE
            WHEN phone IS NULL OR BTRIM(phone) = '' THEN NULL
            WHEN length(regexp_replace(phone, '[^0-9]', '', 'g')) = 11
                 AND left(regexp_replace(phone, '[^0-9]', '', 'g'), 3) = '519'
                THEN substr(regexp_replace(phone, '[^0-9]', '', 'g'), 3)
            ELSE NULLIF(regexp_replace(phone, '[^0-9]', '', 'g'), '')
        END AS phone_norm,
        enabled,
        created_at
    FROM sales.customers
    WHERE deleted_at IS NULL
      AND is_generic = FALSE
      AND enabled = TRUE
      AND document_type = 'SIN_DOCUMENTO'
      AND (document_number IS NULL OR BTRIM(document_number) = '')
)
SELECT phone_norm, COUNT(*) AS total, ARRAY_AGG(id ORDER BY created_at ASC, id ASC) AS customer_ids,
       ARRAY_AGG(name ORDER BY created_at ASC, id ASC) AS names
FROM normalized
WHERE phone_norm IS NOT NULL
GROUP BY phone_norm
HAVING COUNT(*) > 1;
```

### 2.2. Detectar documentos repetidos tras normalizar mayúsculas y espacios
```sql
SELECT
    document_type,
    UPPER(BTRIM(document_number)) AS doc_norm,
    COUNT(*) AS total,
    ARRAY_AGG(id ORDER BY created_at ASC, id ASC) AS customer_ids,
    ARRAY_AGG(name ORDER BY created_at ASC, id ASC) AS names
FROM sales.customers
WHERE deleted_at IS NULL
  AND document_type <> 'SIN_DOCUMENTO'
  AND document_number IS NOT NULL
  AND BTRIM(document_number) <> ''
GROUP BY document_type, UPPER(BTRIM(document_number))
HAVING COUNT(*) > 1;
```

### 2.3. Verificar ventas y cotizaciones asociadas a los IDs en conflicto
Reemplace los UUID encontrados antes de decidir cuál conservar activo:
```sql
SELECT c.id, c.name, c.phone, c.enabled, c.created_at,
       (SELECT COUNT(*) FROM sales.sales s WHERE s.customer_id = c.id) AS total_sales,
       (SELECT COUNT(*) FROM sales.quotations q WHERE q.customer_id = c.id) AS total_quotations
FROM sales.customers c
WHERE c.id IN ('<UUID_DUPLICADO_1>', '<UUID_DUPLICADO_2>')
ORDER BY c.created_at ASC, c.id ASC;
```

---

## 3. Procedimiento Explícito de Resolución (Sin Eliminar Registros)

1. Identifique el registro principal a conservar activo (`<ID_PRINCIPAL>`, normalmente el más antiguo o el que acumula ventas/cotizaciones) y el registro redundante (`<ID_SECUNDARIO>`).
2. **Opción recomendada (desactivación segura, conserva referencias históricas intactas):**
   Si desea conservar ambos registros sin perder historial ni mover FKs:
   ```sql
   UPDATE sales.customers
   SET enabled = FALSE,
       updated_at = CURRENT_TIMESTAMP,
       updated_by = 'ADMIN_DEDUP_CLEANUP'
   WHERE id = '<ID_SECUNDARIO>'
     AND deleted_at IS NULL;
   ```
   *(Como `uq_customers_quick_phone` aplica sobre `enabled = TRUE`, al desactivar `<ID_SECUNDARIO>` el índice único puede crearse limpiamente y ningún comprobante previo pierde su referencia. Asimismo, `POST /customers/quick` ya no volverá a crear duplicados.)*
3. **Opción alternativa (si `<ID_SECUNDARIO>` tiene 0 ventas y 0 cotizaciones, o tras reasignar bajo transacción):**
   ```sql
   -- Solo si total_sales = 0 y total_quotations = 0:
   UPDATE sales.customers
   SET deleted_at = CURRENT_TIMESTAMP,
       updated_at = CURRENT_TIMESTAMP,
       updated_by = 'ADMIN_DEDUP_CLEANUP'
   WHERE id = '<ID_SECUNDARIO>';
   ```
4. **Si Flyway ya intentó ejecutar `V3` y falló antes de limpiar:**
   Repare el historial de Flyway antes de reiniciar:
   ```powershell
   .\mvnw flyway:repair
   ```
   *(O en SQL si usa el usuario dueño del schema `sales`: `DELETE FROM sales.flyway_schema_history WHERE version = '3' AND success = FALSE;`)*

---

## 4. Tratamiento de Snapshots Históricos Antiguos (`Usuario <uuid>` / `Sucursal <uuid>`)

### 4.1. Causa detectada y corrección para nuevos registros
* Anteriormente `SaleService.createDraft` y `QuotationService.create` asignaban `"Usuario " + currentUser.userId()` porque `validate-session-remotely` estaba desactivado por defecto y los JWT de Auth no incluyen `firstName`/`lastName`.
* Ahora MS-03 resuelve el nombre real (`firstName + " " + lastName`) desde el contrato autorizado `GET /api/v1/auth/me` mediante `AuthClientPort.getCurrentUserProfile(bearerToken)` al crear ventas y cotizaciones (sin consultar directamente tablas del schema `auth`).
* **Dependencia pendiente con Auth para `branchName` de cajeros (`ROLE_VENTAS`):** `GET /api/v1/branches/{id}` en Auth exige `ROLE_ADMIN` y `BRANCH_READ`. Mientras Auth no exponga `branchName` en `/api/v1/auth/me` o un endpoint `GET /api/v1/branches/directory` para usuarios autenticados, las ventas creadas por usuarios operativos mantienen `"Sucursal " + branchId` como snapshot técnico cuando reciben `403 BRANCH_READ_FORBIDDEN`.

### 4.2. Cómo tratar registros antiguos ya persistidos
* **No modificar ni sobrescribir snapshots históricos válidos:** cualquier venta o cotización que ya tenga un nombre legible real (`"María Quispe"`, `"Tienda Centro"`) debe preservarse tal como fue emitida.
* **En lectura actual (sin mutar BD):** el BFF del frontend (`src/features/ms03/display-names.ts`) enriquece en modo solo lectura únicamente los registros cuyo `sellerName` o `branchName` contengan un UUID (como `"Usuario ac4e9199-..."`), manteniendo intactos los snapshots reales.
* **Backfill administrativo opcional (fuera de línea):** si un administrador desea regularizar los registros antiguos en base de datos, debe hacerse únicamente mediante un script autorizado que consulte `GET /api/v1/users/{seller_id}` (con token `ADMIN` + `USER_READ`) y actualice **exclusivamente** filas donde `seller_name_snapshot LIKE 'Usuario %'` (conservando `seller_id` intacto), nunca mediante consultas SQL cruzadas al esquema `auth`.
