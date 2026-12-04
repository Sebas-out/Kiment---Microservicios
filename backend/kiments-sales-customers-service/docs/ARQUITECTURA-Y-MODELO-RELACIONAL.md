# KIMENTS POS — Arquitectura y Modelo Relacional
## MS-03 Ventas y Clientes Service

---

## 1. Arquitectura Hexagonal y Modular por Funcionalidad

El microservicio está diseñado siguiendo una arquitectura modular orientada al dominio con separación estricta en capas y Puertos y Adaptadores:

```
com.kiments.salescustomers
├── config                # Configuración de beans, propiedades de clientes REST, OpenAPI y CORS
├── shared                # Clases compartidas transversales (PageResponse, MoneyUtils)
├── exception             # Manejo centralizado de excepciones y ProblemDetail RFC 7807
├── security              # Integración OAuth2 Resource Server, validación de JWT, alcance de sucursal
├── idempotency           # Persistencia de respuestas y prevención de operaciones duplicadas
├── audit                 # Registro de auditoría administrativa inmutable
├── ports                 # Interfaces de integración con otros microservicios
│   ├── auth              # Contrato y cliente para MS-01 Auth Service
│   ├── catalog           # Contrato y cliente para MS-02 Catálogo de productos
│   ├── inventory         # Contrato y cliente para MS-02 Descuento y devolución de existencias
│   └── billing           # Contrato y cliente para futuro MS-04 Facturación electrónica
├── customers             # Gestión de clientes, cliente genérico y cliente rápido
│   ├── controller
│   ├── domain
│   ├── dto
│   ├── repository
│   └── service
├── payments              # Métodos de pago, cuentas bancarias y reglas por sucursal
│   ├── controller
│   ├── domain
│   ├── dto
│   ├── repository
│   └── service
├── numbering             # Series y correlativos comerciales atómicos
│   ├── controller
│   ├── domain
│   ├── dto
│   ├── repository
│   └── service
├── sales                 # Motor de ventas POS, cálculo de precios y confirmación distribuida
│   ├── controller
│   ├── domain
│   ├── dto
│   ├── repository
│   └── service
├── quotations            # Cotizaciones comerciales y conversión a venta
│   ├── controller
│   ├── domain
│   ├── dto
│   ├── repository
│   └── service
├── documents             # Generación de comprobantes y cotizaciones en PDF (A4 y Ticket 80mm)
│   ├── controller
│   └── service
└── reports               # Reportes comerciales de ventas, métricas y exportación Excel
    ├── controller
    ├── dto
    └── service
```

---

## 2. Diagrama de Relaciones de Datos (Schema: `sales`)

```mermaid
erDiagram
    CUSTOMERS ||--o{ SALES : "compras de"
    CUSTOMERS ||--o{ QUOTATIONS : "cotizaciones de"
    DOCUMENT_SERIES ||--o{ SALES : "correlativo nota"
    DOCUMENT_SERIES ||--o{ QUOTATIONS : "correlativo cotización"
    PAYMENT_METHODS ||--o{ PAYMENT_METHOD_ACCOUNTS : "tiene"
    PAYMENT_METHODS ||--o{ BRANCH_PAYMENT_METHOD_SETTINGS : "configurado en"
    PAYMENT_METHODS ||--o{ SALE_PAYMENTS : "utilizado en"
    SALES ||--|{ SALE_ITEMS : "contiene"
    SALES ||--|{ SALE_PAYMENTS : "pagado con"
    SALE_PAYMENTS ||--o{ SALE_PAYMENT_CORRECTIONS : "corregido por"
    SALES ||--o{ SALE_OPERATIONS : "registra sagas"
    QUOTATIONS ||--|{ QUOTATION_ITEMS : "contiene"
    QUOTATIONS ||--o| SALES : "convertido en"

    CUSTOMERS {
        uuid id PK
        string name
        string document_type
        string document_number
        string phone
        string email
        string address
        boolean enabled
        boolean is_generic
        timestamp deleted_at
    }

    DOCUMENT_SERIES {
        uuid id PK
        string document_type
        string series_code
        bigint last_number
        boolean enabled
    }

    PAYMENT_METHODS {
        uuid id PK
        string code UK
        string name
        string kind
        boolean enabled
    }

    PAYMENT_METHOD_ACCOUNTS {
        uuid id PK
        uuid payment_method_id FK
        string label
        string account_number
        string holder
        boolean enabled
    }

    BRANCH_PAYMENT_METHOD_SETTINGS {
        uuid id PK
        uuid branch_id
        uuid payment_method_id FK
        boolean enabled
        boolean require_operation_code
        boolean require_operation_date
        boolean require_operation_time
    }

    SALES {
        uuid id PK
        string order_number UK
        string series_code
        string document_number
        string document_type
        string commercial_status
        string internal_document_status
        string fiscal_status
        string inventory_status
        uuid branch_id
        string branch_name_snapshot
        uuid seller_id
        string seller_name_snapshot
        uuid customer_id FK
        numeric subtotal
        string discount_type
        numeric discount_amount
        numeric total
        uuid quotation_id
    }

    SALE_ITEMS {
        uuid id PK
        uuid sale_id FK
        int line_number
        uuid product_id
        uuid variant_id
        string product_name_snapshot
        string sku_snapshot
        string color_name_snapshot
        string size_name_snapshot
        int quantity
        numeric unit_price
        numeric subtotal
        numeric discount_amount
        numeric total
    }

    SALE_PAYMENTS {
        uuid id PK
        uuid sale_id FK
        uuid payment_method_id FK
        numeric amount_applied
        numeric cash_received
        numeric change_given
        string operation_code
        date operation_date
        time operation_time
    }

    QUOTATIONS {
        uuid id PK
        string quotation_number UK
        string series_code
        uuid customer_id FK
        uuid branch_id
        uuid seller_id
        numeric subtotal
        numeric discount_amount
        numeric total
        string status
        uuid converted_sale_id
    }

    QUOTATION_ITEMS {
        uuid id PK
        uuid quotation_id FK
        int line_number
        uuid product_id
        uuid variant_id
        string product_name_snapshot
        string sku_snapshot
        int quantity
        numeric unit_price
        numeric subtotal
    }

    SALE_OPERATIONS {
        uuid id PK
        uuid sale_id FK
        string operation_type
        string target_service
        string idempotency_key
        string status
    }
```

---

## 3. Justificación del Diseño Relacional

1. **Snapshots Inmutables:**
   * Cuando se emite un comprobante o cotización, los nombres de productos, SKU, color, talla, precio unitario, razón social o nombre del cliente, dirección y documento quedan grabados en columnas de snapshot.
   * Si en el futuro se modifica el nombre de un producto en Catálogo, el precio de una variante o los datos del cliente, los históricos y documentos PDF generados **no cambian**.

2. **Índices Parciales para Unicidad Limpia:**
   * En `sales.customers`:
     ```sql
     CREATE UNIQUE INDEX idx_customers_doc 
     ON sales.customers (document_type, document_number) 
     WHERE document_number IS NOT NULL AND document_number <> '' AND deleted_at IS NULL;
     ```
     Esto garantiza que no existan dos clientes con el mismo DNI o RUC activo, pero permite ilimitados clientes con documento vacío o sin documento (`SIN_DOCUMENTO`).

3. **Separación de Series Comerciales y Fiscales:**
   * `sales.document_series` administra exclusivamente `NOTA_DE_VENTA` y `COTIZACION`.
   * El servicio rechaza con `422 Unprocessable Entity` cualquier intento de configurar series fiscales como `BOLETA` o `FACTURA`.

4. **Bloqueo Pesimista en Correlativos:**
   * Para evitar colisiones de numeración bajo concurrencia de múltiples cajeros, `NumberingService` ejecuta una consulta con `SELECT ... FOR UPDATE` (`LockModeType.PESSIMISTIC_WRITE`) garantizando números estrictamente correlativos sin saltos concurrentes.

5. **Precisión Monetaria `NUMERIC(12, 2)`:**
   * Todas las columnas monetarias usan `NUMERIC(12, 2)` en PostgreSQL y `BigDecimal` con escala 2 y redondeo `HALF_UP` en Java. Queda estrictamente prohibido el uso de `float` o `double`.
