# KIMENTS POS — Guía de Integración y Contrato de API para Frontend
## Microservicio MS-03: Ventas y Clientes (`kiments-sales-customers-service`)

> **Destinatario:** Equipo de Frontend (Next.js / TypeScript).  
> **Puerto Backend Local:** `http://localhost:8083`  
> **Swagger UI / OpenAPI 3:** `http://localhost:8083/swagger-ui.html` | `/v3/api-docs`  
> **Versión:** `v1.0.0` (Java 21 / Spring Boot 3.5.16)

---

## 1. Convenciones Globales y Autenticación

### 1.1. Cabeceras HTTP Requeridas
* `Authorization: Bearer <JWT>`: Token emitido por Auth Service (MS-01).
* `Content-Type: application/json`: Para todo request con cuerpo JSON.
* `Idempotency-Key: <UUID>`: **Obligatorio** en operaciones críticas (`confirmar venta`, `convertir cotización`, `anular venta`). Previene duplicaciones por doble clic o reconexión de red.

### 1.2. Paginación Estándar (`PageResponse<T>`)
Todas las búsquedas paginadas retornan la siguiente estructura:
```typescript
export interface PageResponse<T> {
  content: T[];
  page: number;           // Página actual (0-indexed)
  size: number;           // Elementos por página
  totalElements: number;  // Total global de registros
  totalPages: number;     // Total de páginas calculadas
  last: boolean;          // true si es la última página
}
```

### 1.3. Manejo de Errores Estándar (RFC 7807 `ProblemDetails`)
Cuando el backend responde con error (4xx / 5xx), el payload tiene siempre esta forma:
```typescript
export interface ApiError {
  type: string;                 // URL identificadora del tipo de error
  title: string;                // Título breve y legible
  status: number;               // Código HTTP (400, 401, 403, 404, 409, 503)
  detail: string;               // Explicación amigable para mostrar o loguear
  code: string;                 // Código interno (ej: "INSUFFICIENT_STOCK", "GENERIC_CUSTOMER_CANNOT_BE_MODIFIED")
  correlationId: string;        // UUID para soporte y trazas
  fieldErrors?: {               // Lista de fallos de validación en formularios
    field: string;
    message: string;
  }[];
}
```

---

## 2. Tipos TypeScript Compartidos

Puedes copiar y pegar estas interfaces directamente en tus carpetas de `src/features/...`:

```typescript
// --- ENUMS ---
export type DocumentType = 'SIN_DOCUMENTO' | 'DNI' | 'RUC' | 'CE' | 'PASAPORTE';
export type SaleDocumentType = 'NOTA_DE_VENTA' | 'BOLETA' | 'FACTURA'; // Facturación futura manejará BOLETA/FACTURA
export type PriceType = 'REGULAR' | 'WHOLESALE';
export type DiscountType = 'NONE' | 'PERCENT' | 'FIXED';
export type CommercialStatus = 'DRAFT' | 'CONFIRMING' | 'CONFIRMED' | 'CANCELLED';
export type InternalDocumentStatus = 'NONE' | 'EMITTED' | 'ANNULLED';
export type FiscalStatus = 'NOT_APPLICABLE' | 'PENDING_BILLING' | 'EMITTED' | 'REJECTED';
export type InventoryStatus = 'PENDING' | 'DEDUCTED' | 'FAILED' | 'RETURNED';
export type QuotationStatus = 'ACTIVE' | 'CONVERTED' | 'EXPIRED' | 'CANCELLED';
export type PaymentMethodKind = 'CASH' | 'DIGITAL_WALLET' | 'TRANSFER' | 'CARD' | 'OTHER';

// --- CLIENTES ---
export interface Customer {
  id: string; // UUID
  name: string;
  documentType: DocumentType;
  documentNumber: string | null;
  phone: string | null;
  email: string | null;
  address: string | null;
  enabled: boolean;
  isGeneric: boolean; // true para el CLIENTE GENERAL inmutable
  createdAt: string;  // ISO Instant
  updatedAt: string;
  createdBy: string | null;
  updatedBy: string | null;
  version: number;
}

export interface QuickCustomerResponse extends Customer {
  created: boolean;                 // true si se creó un nuevo registro, false si se reutilizó
  reused: boolean;                  // true si se reutilizó un cliente rápido activo existente
  resolution: 'CREATED' | 'REUSED'; // indicador explícito para UX/BFF
}

export interface CustomerCandidate {
  id: string;
  name: string;
  documentType: DocumentType;
  documentNumber: string | null;
  phone: string | null;
  enabled: boolean;
  isGeneric: boolean;
  createdAt: string;
}

export type CustomerSortBy = 'createdAt' | 'name';
export type SortDirection = 'asc' | 'desc';

export interface CustomerPurchaseSummary {
  customerId: string;
  totalSpent: number;
  salesCount: number;
  averageTicket: number;
  lastPurchaseAt: string | null;
}

// --- MÉTODOS DE PAGO Y CAJA POS ---
export interface PaymentMethodAccount {
  id: string;
  label: string;          // Ej: "BCP Soles", "Yape Titular"
  accountNumber: string;  // Número de cuenta, CCI o celular
  holder: string | null;  // Titular
  enabled: boolean;
}

export interface PaymentMethod {
  id: string;
  code: string;           // "EFECTIVO", "YAPE", "PLIN", etc.
  name: string;           // Editable
  description: string | null;
  kind: PaymentMethodKind;
  enabled: boolean;
  accounts: PaymentMethodAccount[];
}

export interface PosPaymentOption {
  paymentMethodId: string;
  code: string;
  name: string;
  kind: PaymentMethodKind;
  enabledInBranch: boolean;
  requireOperationCode: boolean; // Si es true, el cajero debe ingresar código de voucher
  requireOperationDate: boolean;
  requireOperationTime: boolean;
  accounts: PaymentMethodAccount[];
}

// --- VENTAS Y PREVIEW ---
export interface CreateSaleItem {
  variantId: string;
  quantity: number;
  priceType: PriceType;
}

export interface CreateSalePayment {
  paymentMethodId: string;
  amountApplied: number;
  cashReceived?: number;
  changeGiven?: number;
  operationCode?: string;
  operationDate?: string; // "YYYY-MM-DD"
  operationTime?: string; // "HH:mm:ss"
}

export interface SaleItem {
  id: string;
  lineNumber: number;
  productId: string;
  variantId: string;
  productName: string;
  sku: string;
  colorName: string | null;
  sizeName: string | null;
  quantity: number;
  priceType: PriceType;
  unitPrice: number;
  subtotal: number;
  discountAmount: number;
  total: number;
}

export interface SalePayment {
  id: string;
  paymentMethodId: string;
  paymentMethodCode: string;
  paymentMethodName: string;
  paymentMethodKind: string;
  accountReference: string | null;
  amountApplied: number;
  cashReceived: number | null;
  changeGiven: number | null;
  operationCode: string | null;
  operationDate: string | null;
  operationTime: string | null;
  createdAt: string;
}

export interface Sale {
  id: string;
  orderNumber: string;               // Ej: "ORD-20261129-0001"
  orderSequence: number;             // Ej: 42 (secuencia corta global PostgreSQL asignada al crear borrador)
  seriesCode: string | null;         // Ej: "NV01"
  documentNumber: string | null;     // Ej: "NV01-00000042"
  documentType: SaleDocumentType;
  commercialStatus: CommercialStatus;
  internalDocumentStatus: InternalDocumentStatus;
  fiscalStatus: FiscalStatus;
  inventoryStatus: InventoryStatus;
  branchId: string;
  branchName: string;
  sellerId: string;
  sellerName: string;
  customerId: string;
  customerName: string;
  customerDocumentType: string;
  customerDocumentNumber: string | null;
  customerAddress: string | null;
  customerPhone: string | null;
  customerEmail: string | null;
  subtotal: number;
  discountType: DiscountType | null;
  discountValue: number | null;
  discountAmount: number;
  total: number;
  observations: string | null;
  cancelReason: string | null;
  cancelledAt: string | null;
  cancelledBy: string | null;
  quotationId: string | null;
  items: SaleItem[];
  payments: SalePayment[];
  createdAt: string;
  updatedAt: string;
  version: number;
}

export interface PreviewLine {
  variantId: string;
  productName: string;
  sku: string;
  colorName: string | null;
  sizeName: string | null;
  quantity: number;
  unitPrice: number;
  priceType: PriceType;
  subtotal: number;
  discountAmount: number;
  total: number;
}

export interface SalePreviewResponse {
  subtotal: number;
  discountType: DiscountType | null;
  discountValue: number | null;
  discountAmount: number;
  total: number;
  lines: PreviewLine[];
}

// --- COTIZACIONES ---
export interface QuotationItem {
  id: string;
  lineNumber: number;
  productId: string;
  variantId: string;
  productName: string;
  sku: string;
  colorName: string | null;
  sizeName: string | null;
  imageUrl: string | null;
  quantity: number;
  priceType: PriceType;
  unitPrice: number;
  subtotal: number;
}

export interface Quotation {
  id: string;
  quotationNumber: string; // Ej: "COT01-00000015"
  seriesCode: string;
  customerId: string;
  customerName: string;
  customerDocumentType: string;
  customerDocumentNumber: string | null;
  customerPhone: string | null;
  customerEmail: string | null;
  customerAddress: string | null;
  branchId: string;
  branchName: string;
  sellerId: string;
  sellerName: string;
  subtotal: number;
  discountAmount: number;
  total: number;
  status: QuotationStatus;
  observations: string | null;
  convertedSaleId: string | null;
  items: QuotationItem[];
  createdAt: string;
  updatedAt: string;
  version: number; // Enviar en PATCH para control optimista de concurrencia
}

export interface UpdateQuotationRequest {
  customerId?: string;
  branchId?: string;
  items?: {
    variantId: string;
    quantity: number;
    priceType: PriceType;
    imageUrl?: string | null;
  }[];
  discountAmount?: number;
  observations?: string; // "" limpia observaciones
  version?: number;      // Recomendado enviar siempre quotation.version
}

// --- REPORTES ---
export interface SalesSummaryResponse {
  totalAmount: number;
  netAmount: number;
  taxAmount: number;
  totalDiscount: number;
  totalSalesCount: number;
  confirmedSalesCount: number;
  canceledSalesCount: number;
  averageTicket: number;
  from: string;
  to: string;
}

export interface DailyTrendPoint {
  date: string; // "YYYY-MM-DD"
  totalAmount: number;
  salesCount: number;
}
```

---

## 3. Endpoints por Módulo de Pantalla

### 3.1. Clientes (`src/features/customers/`)

#### 1. Obtener Cliente Genérico (Default en POS)
* **`GET /api/v1/customers/generic`**
* **Headers:** `Authorization: Bearer <token>`
* **Respuesta 200 OK:**
  ```json
  {
    "id": "00000000-0000-0000-0000-000000000001",
    "name": "CLIENTE GENERAL",
    "documentType": "SIN_DOCUMENTO",
    "documentNumber": null,
    "phone": null,
    "email": null,
    "address": null,
    "enabled": true,
    "isGeneric": true
  }
  ```

#### 2. Registro o Reutilización Rápida por Celular (POS Modal)
* **`POST /api/v1/customers/quick`**
* **Body:**
  ```json
  {
    "name": "CLIENTE 940171614",
    "phone": "+51 940 171 614",
    "email": null,
    "address": null
  }
  ```
* **Comportamiento:**
  * Normaliza el teléfono a dígitos puros (unifica `+51 940 171 614`, `940-171-614`, `940171614` -> `940171614`).
  * **Si se crea nuevo:** responde **HTTP `201 Created`** con `QuickCustomerResponse` (`created: true`, `reused: false`, `resolution: "CREATED"`).
  * **Si ya existe un cliente rápido activo equivalente:** lo reutiliza y responde **HTTP `200 OK`** (`created: false`, `reused: true`, `resolution: "REUSED"`), conservando todos los campos de `Customer`.
  * **Si hay varios clientes asociados al teléfono:** responde **HTTP `409 Conflict`** con `code: "MULTIPLE_CUSTOMERS_WITH_PHONE"` y `candidates: CustomerCandidate[]` para que el frontend permita seleccionar uno.
  * **Si existe un cliente rápido inactivo equivalente:** responde **HTTP `409 Conflict`** con `code: "INACTIVE_QUICK_CUSTOMER_EXISTS"` y `existingCustomer: CustomerCandidate` (no lo reactiva silenciosamente).

#### 3. Registro Completo de Cliente (Formulario Maestro)
* **`POST /api/v1/customers`**
* **Body:**
  ```json
  {
    "name": "SERVICIOS LOGISTICOS S.A.C.",
    "documentType": "RUC",
    "documentNumber": "20601234567",
    "phone": "999888777",
    "email": "contacto@servicios.pe",
    "address": "Av. República de Panamá 3540, San Isidro",
    "enabled": true
  }
  ```
* **Validaciones:**
  * DNI: 8 dígitos numéricos.
  * RUC: 11 dígitos numéricos.
  * CE / Pasaporte: 6 a 12 caracteres alfanuméricos (se normaliza espacios y mayúsculas).
  * `SIN_DOCUMENTO`: limpia `documentNumber` a `null` y no aplica restricción de unicidad por documento.
  * No permite documentos duplicados entre clientes no eliminados en creación ni edición (HTTP `409` `DOCUMENT_NUMBER_DUPLICATE`).

#### 4. Búsqueda, Ordenación Nativa y Paginación de Clientes
* **`GET /api/v1/customers?query=carlos&documentType=DNI&enabled=true&sortBy=name&sortDir=asc&page=0&size=10`**
* **Parámetros de ordenación nativa (lista blanca estricta):**
  * `sortBy`: `createdAt` (predeterminado) | `name`
  * `sortDir`: `desc` (predeterminado cuando `sortBy=createdAt`) | `asc` (predeterminado cuando `sortBy=name`)
  * Compatibilidad temporal: si el BFF aún envía `nameOrder=asc|desc` sin `sortBy`, también se respeta.
  * Opciones soportadas:
    * Más recientes (default): sin parámetros o `sortBy=createdAt&sortDir=desc`
    * Más antiguos: `sortBy=createdAt&sortDir=asc`
    * Nombre A–Z (natural español): `sortBy=name&sortDir=asc` (`Cliente 2` antes que `Cliente 10`, insensible a mayúsculas/tildes)
    * Nombre Z–A (natural español): `sortBy=name&sortDir=desc`
  * Todos los ordenamientos aplican desempate estable por `id ASC` sobre todo el conjunto filtrado **antes de paginar**.
  * Valores inválidos retornan HTTP `400` `INVALID_SORT_PARAMETER`.
* **Respuesta 200 OK:** `PageResponse<Customer>`

#### 5. Resumen de Compras del Cliente (Drawer / Ficha)
* **`GET /api/v1/customers/{id}/purchase-summary`**
* **Respuesta 200 OK:** `CustomerPurchaseSummary`

---

### 3.2. Caja POS y Métodos de Pago (`src/features/sales/` y `src/features/payments/`)

#### 1. Obtener Opciones de Pago para la Caja Actual
* **`GET /api/v1/pos/payment-options?branchId={branchId}`**
* **Uso:** Al cargar la pantalla del POS, llama a este endpoint para renderizar los botones de pago habilitados para la tienda del cajero y saber si debes exigir o no el código de voucher.
* **Respuesta 200 OK:**
  ```json
  [
    {
      "paymentMethodId": "33333333-3333-3333-3333-333333333331",
      "code": "EFECTIVO",
      "name": "Efectivo Soles",
      "kind": "CASH",
      "enabledInBranch": true,
      "requireOperationCode": false,
      "requireOperationDate": false,
      "requireOperationTime": false,
      "accounts": []
    },
    {
      "paymentMethodId": "33333333-3333-3333-3333-333333333332",
      "code": "YAPE",
      "name": "Yape Móvil",
      "kind": "DIGITAL_WALLET",
      "enabledInBranch": true,
      "requireOperationCode": true,
      "requireOperationDate": false,
      "requireOperationTime": false,
      "accounts": [
        {
          "id": "44444444-4444-4444-4444-444444444441",
          "label": "Yape Empresa Kiments",
          "accountNumber": "987654321",
          "holder": "KIMENTS PERU S.A.C.",
          "enabled": true
        }
      ]
    }
  ]
  ```

#### 2. Previsualizar Totales y Descuentos (Preview en Vivo)
* **`POST /api/v1/sales/preview`**
* **Uso:** Llámalo en tiempo real cada vez que el cajero modifica el carrito o ingresa un descuento global. El backend consulta los precios vigentes en Catálogo, calcula subtotales y reparte céntimos exactos por línea.
* **Body:**
  ```json
  {
    "branchId": "b0a80123-8c45-1234-818c-123456789abc",
    "customerId": "00000000-0000-0000-0000-000000000001",
    "documentType": "NOTA_DE_VENTA",
    "discountType": "FIXED_AMOUNT",
    "discountValue": 10.00,
    "items": [
      {
        "variantId": "a0a80123-8c45-1234-818c-987654321fed",
        "quantity": 2,
        "priceType": "REGULAR"
      }
    ]
  }
  ```
* **Respuesta 200 OK:** `SalePreviewResponse`

---

### 3.3. Flujo de Emisión de Venta (2 Pasos: Draft + Confirm)

Para garantizar consistencia y proteger la red contra fallos de timeout:

```
[ FRONTEND ] ──── 1. POST /api/v1/sales (Crea Borrador) ────────► [ MS-03 ]
             ◄─── Retorna { id: "sale-uuid", status: "DRAFT" } ──
             
[ FRONTEND ] ──── 2. POST /api/v1/sales/{id}/confirm ───────────► [ MS-03 ]
             Header: Idempotency-Key: <crypto.randomUUID()>
             ◄─── Retorna Venta { status: "CONFIRMED", ... } ────
```

#### Paso 1: Crear Borrador Persistente
* **`POST /api/v1/sales`**
* **Body:**
  ```json
  {
    "branchId": "b0a80123-8c45-1234-818c-123456789abc",
    "customerId": "00000000-0000-0000-0000-000000000001",
    "documentType": "NOTA_DE_VENTA",
    "seriesCode": "NV01",
    "discountType": "FIXED_AMOUNT",
    "discountValue": 5.00,
    "observations": "Cliente solicitó bolsa ecológica",
    "items": [
      {
        "variantId": "a0a80123-8c45-1234-818c-987654321fed",
        "quantity": 2,
        "priceType": "REGULAR"
      }
    ],
    "payments": [
      {
        "paymentMethodId": "33333333-3333-3333-3333-333333333331",
        "amountApplied": 55.00,
        "cashReceived": 100.00,
        "changeGiven": 45.00
      }
    ]
  }
  ```
* **Respuesta 201 Created:** Objeto `Sale` en estado `commercialStatus: "DRAFT"`.

#### Paso 2: Confirmar Venta y Cobro
* **`POST /api/v1/sales/{id}/confirm`**
* **Headers Obligatorios:**
  * `Authorization: Bearer <token>`
  * `Idempotency-Key: <UUID>` (Ej: `crypto.randomUUID()`)
* **Body:**
  ```json
  {}
  ```
* **Comportamiento del Backend:**
  1. Verifica que la suma de pagos cubra exactamente el total de la venta.
  2. Asigna correlativo consecutivo (ej: `NV01-00000042`) bajo bloqueo pessimista.
  3. Descuenta stock en MS-02 Inventario.
  4. Cambia estado a `CONFIRMED`.
* **Respuesta 200 OK:** Objeto `Sale` con `documentNumber: "NV01-00000042"` y `commercialStatus: "CONFIRMED"`.

> [!NOTE]
> **Alerta de Entorno Actual (Stock):**
> Dado que MS-02 aún no implementa el endpoint de descuento de stock, la llamada a confirmación retornará HTTP `503 INVENTORY_CONTRACT_UNAVAILABLE`. Tu frontend puede capturar este error de forma elegante y mostrar: *"Venta guardada en borrador; el descuento automático de stock está en mantenimiento"*.

---

### 3.4. Historial de Ventas y Acciones (`src/features/sales-history/`)

#### 1. Listado con Filtros
* **`GET /api/v1/sales?branchId={}&status=CONFIRMED&orderSequence=42&query={}&from=2026-11-01T00:00:00Z&to=2026-11-29T23:59:59Z&page=0&size=15`**
* **Filtros disponibles:**
  * `orderSequence`: filtro exacto por número de pedido corto (`Long`, ej. `42`).
  * `orderNumber`: filtro exacto por código heredado `ORD-...`.
  * `query`: búsqueda libre (coincide con `orderNumber`, `documentNumber`, `customerName`, `customerDocNum` y, si es numérico como `42` o `#42`, también con `orderSequence`).
* **Respuesta 200 OK:** `PageResponse<Sale>` (incluye `orderSequence`, `orderNumber` y `sellerName` real resuelto desde Auth al crear).

#### 2. Detalle Completo de una Venta
* **`GET /api/v1/sales/{id}`**
* **Respuesta 200 OK:** `Sale`

#### 3. Anular Venta
* **`POST /api/v1/sales/{id}/cancel`**
* **Headers:** `Idempotency-Key: <UUID>`
* **Body:**
  ```json
  {
    "reason": "El cliente devolvió los productos por cambio de talla"
  }
  ```
* **Respuesta 200 OK:** `Sale` con `commercialStatus: "CANCELED"`.

#### 4. Corrección Administrativa de Pago
* **`POST /api/v1/sales/{id}/payments/{paymentId}/corrections`**
* **Uso:** Cuando el cajero marcó efectivo pero el cliente pagó con Yape. No altera el monto total cobrado.
* **Body:**
  ```json
  {
    "newPaymentMethodId": "33333333-3333-3333-3333-333333333332",
    "newAmount": 55.00,
    "newOperationCode": "YAP-102938",
    "reason": "Cajero seleccionó Efectivo por error"
  }
  ```
* **Respuesta 200 OK:** `SalePayment` actualizado.

---

### 3.5. Descarga e Impresión de Documentos PDF (`/api/v1/documents`)

Los endpoints devuelven directamente un stream binario con `Content-Type: application/pdf`.

```typescript
// Función helper para abrir el PDF en una pestaña nueva o imprimir en el POS
export async function printSaleTicket(saleId: string, format: 'TICKET_80' | 'A4' = 'TICKET_80') {
  const response = await fetch(`/api/backend/sales/${saleId}/documents/pdf?format=${format}`, {
    headers: { Authorization: `Bearer ${token}` }
  });
  const blob = await response.blob();
  const fileURL = URL.createObjectURL(blob);
  window.open(fileURL, '_blank');
}
```

* **Ticket Térmico POS 80mm:**
  `GET /api/v1/sales/{id}/documents/pdf?format=TICKET_80`
* **Comprobante Comercial A4:**
  `GET /api/v1/sales/{id}/documents/pdf?format=A4`
* **Cotización A4:**
  `GET /api/v1/quotations/{id}/documents/pdf`

---

### 3.6. Cotizaciones (`src/features/quotations/`)

#### 1. Emitir Cotización
* **`POST /api/v1/quotations`**
* **Regla:** No permite cliente genérico; acepta cualquier cliente registrado habilitado (formal con documento o cliente rápido con celular, nunca genérico). No cobra ni reserva stock.
* **Body:**
  ```json
  {
    "customerId": "c1a80123-8c45-1234-818c-111111111111",
    "branchId": "b0a80123-8c45-1234-818c-123456789abc",
    "seriesCode": "COT01",
    "discountAmount": 10.00,
    "observations": "Precios promocionales vigentes por 7 días calendario",
    "items": [
      {
        "variantId": "a0a80123-8c45-1234-818c-987654321fed",
        "quantity": 5,
        "priceType": "REGULAR",
        "imageUrl": "https://cdn.kiments.pe/polo.jpg"
      }
    ]
  }
  ```
* **Respuesta 201 Created:** `Quotation` con `quotationNumber: "COT01-00000015"` y `version: 0`.

#### 2. Editar Cotización Activa (`PATCH /api/v1/quotations/{id}`)
* **Permiso requerido:** `QUOTATION_CREATE` (y acceso autorizado a la sucursal actual y de destino).
* **Uso:** Permite edición parcial (solo `observations`) o edición completa desde la pantalla tipo POS (cliente, sucursal, ítems, tipo de precio `REGULAR`/`WHOLESALE`, descuento y observaciones). No cobra, no descuenta ni reserva stock. Conserva `id`, `quotationNumber`, `seriesCode` y `createdAt`.
* **Reglas de campos omitidos vs vacíos y recálculo:**
  * **`items` omitido (`undefined`/`null`) y sin cambio de `branchId`:** conserva los ítems, precios unitarios y `subtotal` originales (si solo envías `observations`, no consulta Catálogo ni cambia precios/totales).
  * **`items: []` (array vacío):** rechazado (`400 EMPTY_QUOTATION_ITEMS`).
  * **`items` enviado (no vacío) o cambio de `branchId`:** recalcula en el servidor todos los precios (`REGULAR`/`WHOLESALE`) y totales consultando Catálogo (ignora cualquier precio o total enviado por el navegador).
  * **`discountAmount` omitido:** conserva el descuento actual (si recalcular ítems reduce el `subtotal` por debajo del descuento previo, devuelve `400 INVALID_DISCOUNT_AMOUNT`). Para quitar el descuento envía `"discountAmount": 0`.
  * **`observations` omitido:** conserva las observaciones actuales. Si se envía `""` o espacios en blanco, limpia el campo a `null`.
  * **`customerId` omitido:** conserva el cliente actual. Si se envía, exige cliente registrado habilitado no genérico (acepta clientes rápidos sin documento).
  * **`version`:** enviar `quotation.version` para control optimista de concurrencia.
* **Ejemplo Edición Completa (POS):**
  ```json
  {
    "customerId": "c1a80123-8c45-1234-818c-111111111111",
    "branchId": "b0a80123-8c45-1234-818c-123456789abc",
    "items": [
      {
        "variantId": "a0a80123-8c45-1234-818c-987654321fed",
        "quantity": 3,
        "priceType": "WHOLESALE",
        "imageUrl": "https://cdn.kiments.pe/polo.jpg"
      }
    ],
    "discountAmount": 15.00,
    "observations": "Actualizado con precio por mayor",
    "version": 0
  }
  ```
* **Ejemplo Solo Observaciones (Retrocompatible):**
  ```json
  {
    "observations": "Coordinar recojo en tienda",
    "version": 0
  }
  ```
* **Errores específicos de `PATCH /api/v1/quotations/{id}`:**
  * `409 QUOTATION_VERSION_CONFLICT`: la cotización fue modificada por otro usuario (`expectedVersion` != `currentVersion`).
  * `409 QUOTATION_CONVERSION_IN_PROGRESS`: otra operación está convirtiendo la cotización a venta.
  * `422 QUOTATION_NOT_EDITABLE`: cotización en estado `CONVERTED`, `CANCELLED` o `EXPIRED`.
  * `422 GENERIC_CUSTOMER_NOT_ALLOWED_FOR_QUOTATION` / `CUSTOMER_DISABLED` / `VARIANT_DISABLED`.
  * `403 BRANCH_ACCESS_DENIED`: sin permiso sobre la sucursal original o de destino.
  * `400 EMPTY_QUOTATION_ITEMS` / `DUPLICATE_VARIANT_IN_ITEMS` / `INVALID_DISCOUNT_AMOUNT`.

#### 3. Convertir Cotización a Venta Definitiva
* **`POST /api/v1/quotations/{id}/convert-to-sale`**
* **Headers:** `Idempotency-Key: <UUID>`
* **Uso:** Convierte la cotización en una venta formal congelando los precios cotizados, sin importar si los precios del catálogo subieron.
* **Body:**
  ```json
  {
    "seriesCode": "NV01",
    "payments": [
      {
        "paymentMethodId": "33333333-3333-3333-3333-333333333331",
        "amountApplied": 250.00
      }
    ]
  }
  ```
* **Respuesta 200 OK:** Objeto `Sale` confirmado.

---

### 3.7. Reportes Comerciales y Exportación (`src/features/reports/`)

| Gráfico / Componente Visual | Endpoint | Parámetros Query | Tipo de Respuesta |
|---|---|---|---|
| **KPI Cards** (Venta Total, Ticket Promedio, Comprobantes) | `GET /api/v1/reports/sales/summary` | `branchId`, `from`, `to` (YYYY-MM-DD) | `SalesSummaryResponse` |
| **Gráfico de Tendencia** (Línea Diaria) | `GET /api/v1/reports/sales/daily` | `branchId`, `from`, `to` | `DailyTrendPoint[]` |
| **Distribución Comprobantes** (Barras) | `GET /api/v1/reports/sales/by-document-type` | `branchId`, `from`, `to` | `[{ documentType, count, totalAmount }]` |
| **Gráfico Dona** (Emitidas vs Anuladas) | `GET /api/v1/reports/sales/by-status` | `branchId`, `from`, `to` | `[{ status, count, totalAmount }]` |
| **Comparativa de Tiendas** | `GET /api/v1/reports/sales/by-branch` | `from`, `to` | `[{ branchId, branchName, salesCount, totalAmount }]` |
| **Botón "Descargar Excel"** | `GET /api/v1/reports/sales/excel` | `branchId`, `from`, `to` | Binario `.xlsx` con 2 pestañas ("Resumen" y "Detalle") |

---

## 4. Checklist Rápido de Validación para el Frontend

1. [ ] Reemplazar las lecturas y escrituras de `sessionStorage.getItem("kiments:...")` por las llamadas a estos endpoints a través de Next.js BFF (`/api/backend/...`).
2. [ ] Usar el UUID `00000000-0000-0000-0000-000000000001` como cliente por defecto al iniciar una venta.
3. [ ] Para el checkout rápido de clientes nuevos en caja, llamar a `POST /api/v1/customers/quick` enviando nombre y teléfono.
4. [ ] Siempre enviar `Idempotency-Key` (`crypto.randomUUID()`) en la confirmación de venta y conversión de cotizaciones.
5. [ ] En los reportes, las fechas deben enviarse en formato `YYYY-MM-DD`. El backend asume la zona horaria comercial oficial `America/Lima`.
6. [ ] Los comprobantes comerciales permitidos en esta etapa son exclusivamente de tipo `NOTA_DE_VENTA` con serie `NV01`.
