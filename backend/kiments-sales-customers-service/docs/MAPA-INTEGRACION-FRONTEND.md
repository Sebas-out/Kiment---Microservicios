# KIMENTS POS — Mapa de Integración Frontend (Next.js BFF)
## Sustitución de `sessionStorage` por Endpoints de MS-03

---

## 1. Estrategia de Autenticación con Next.js BFF

El frontend de KIMENTS utiliza el patrón **Backend-For-Frontend (BFF)** con Next.js:
1. Las credenciales de login residen en una cookie `HttpOnly` y `Secure`.
2. Las rutas API de Next.js (`/app/api/...`) extraen el `access_token` de la sesión segura del servidor y lo reenvían en la cabecera `Authorization: Bearer <token>` hacia los microservicios backend.
3. El frontend cliente **nunca maneja secretos de base de datos ni tokens JWT directamente en JavaScript**.

---

## 2. Mapa Detallado de Pantallas y Endpoints

### 2.1. Módulo de Clientes (`src/features/customers/`)

| Archivo / Componente Frontend | Implementación Actual (Simulación) | Endpoint Real MS-03 | Parámetros / Body |
|---|---|---|---|
| `store.ts` (`useCustomers`) | `sessionStorage.getItem("kiments:customer-drafts:...")` | `GET /api/v1/customers` | `?query={}&documentType={}&enabled={}&sortBy=createdAt|name&sortDir=desc|asc&page=0&size=20` |
| `customers.tsx` (Formulario Crear) | Guarda objeto en array local | `POST /api/v1/customers` | `{ name, documentType, documentNumber, phone, email, address, enabled }` |
| `customers.tsx` (Registro Rápido) | N/A | `POST /api/v1/customers/quick` | `{ name, phone, email, address }` → `201 Created` o `200 OK` (`reused: true`), `409` en conflictos |
| Selector Cliente POS | Objeto estático `generic` | `GET /api/v1/customers/generic` | Retorna el cliente genérico inmutable del sistema |
| `customers.tsx` (Edición) | `map(item => item.id === id ? ...)` | `PATCH /api/v1/customers/{id}` | `{ name, documentType, documentNumber, phone, email, address }` |
| `customers.tsx` (Eliminación) | `filter(item => item.id !== id)` | `DELETE /api/v1/customers/{id}` | Eliminación lógica (`deleted_at`) |
| Ficha de Cliente / Drawer | N/A | `GET /api/v1/customers/{id}/purchase-summary` | Total acumulado, ticket promedio y última compra |

---

### 2.2. Módulo de Métodos de Pago (`src/features/payments/`)

| Archivo / Componente Frontend | Implementación Actual | Endpoint Real MS-03 | Parámetros / Body |
|---|---|---|---|
| `store.ts` (`usePayments`) | `sessionStorage.getItem("kiments:payment-drafts:...")` | `GET /api/v1/payment-methods` | Listado de métodos habilitados y cuentas |
| `payment-methods.tsx` (Crear método) | Agrega a array en storage | `POST /api/v1/payment-methods` | `{ code, name, description, kind, enabled }` |
| Cuentas Bancarias / Billeteras | Sub-array de strings | `POST /api/v1/payment-methods/{id}/accounts` | `{ label, accountNumber, holder, enabled }` |
| Reglas por Sucursal | Diccionario `branches[branch][method]` | `GET /api/v1/branches/{branchId}/payment-method-settings` | Requisitos de código de operación, fecha y hora |
| Reglas por Sucursal (Guardar) | Guarda en storage local | `PUT /api/v1/branches/{branchId}/payment-method-settings` | `{ rules: [{ paymentMethodId, enabled, requireOperationCode, ... }] }` |
| Caja POS (`pos.tsx`) | Métodos locales | `GET /api/v1/pos/payment-options?branchId=...` | Métodos habilitados y requisitos para la caja |

---

### 2.3. Módulo de Series y Correlativos (`src/features/billing/series.tsx`)

| Archivo / Componente Frontend | Implementación Actual | Endpoint Real MS-03 | Nota de Arquitectura |
|---|---|---|---|
| `series-store.ts` (`useSeries`) | Array estático en storage | `GET /api/v1/numbering/series` | Administra `NOTA_DE_VENTA` y `COTIZACION`. |
| `series.tsx` (Crear Serie) | Modifica storage | `POST /api/v1/numbering/series` | Rechaza series fiscales con `FISCAL_SERIES_NOT_MANAGED`. |
| `series.tsx` (Editar Serie) | Modifica storage | `PATCH /api/v1/numbering/series/{id}` | Prohíbe modificar serie usada o retroceder número. |

> **Composición en Pantalla Única:** La pantalla de Series del frontend consultará al BFF. El BFF consultará a MS-03 las series comerciales y a MS-04 las series fiscales (cuando esté desplegado), unificando la vista para el usuario administrador sin duplicar responsabilidades de correlativo.

---

### 2.4. Módulo de Ventas POS (`src/features/sales/pos.tsx`)

| Archivo / Componente Frontend | Implementación Actual | Endpoint Real MS-03 | Flujo y Buenas Prácticas |
|---|---|---|---|
| Cálculo de Totales y Descuentos | Lógica manual en cliente | `POST /api/v1/sales/preview` | Valida precios oficiales de catálogo y distribuye céntimos exactos. |
| Botón "Confirmar Venta" | Genera objeto y graba storage | `POST /api/v1/sales` seguido de `POST /api/v1/sales/{id}/confirm` | Envía `Idempotency-Key: crypto.randomUUID()` para evitar duplicaciones por doble clic. |

---

### 2.5. Módulo de Historial de Ventas (`src/features/sales-history/`)

| Archivo / Componente Frontend | Implementación Actual | Endpoint Real MS-03 |
|---|---|---|
| `store.ts` (`useHistory`) | `sessionStorage.getItem("kiments:sale-history:...")` | `GET /api/v1/sales?branchId={}&status={}&orderSequence={}&from={}&to={}&page=0` |

> **Retiro de Ordenación Provisional del BFF (`src/features/ms03/customer-order.ts`):**
> Una vez actualizado el selector de orden del frontend para enviar `sortBy=name&sortDir=asc` (A–Z), `sortBy=name&sortDir=desc` (Z–A), `sortBy=createdAt&sortDir=desc` (Más recientes, default) o `sortBy=createdAt&sortDir=asc` (Más antiguos) en lugar de `nameOrder`, puede eliminarse la agregación multipágina `orderedCustomers(...)` en `src/app/api/sales/[...path]/route.ts`. MS-03 ordena nativamente en PostgreSQL sobre todo el conjunto filtrado antes de paginar.
| Ver Detalle de Venta | Lectura de array local | `GET /api/v1/sales/{id}` |
| Botón "Imprimir Ticket 80mm" | Generador de string local | `GET /api/v1/sales/{id}/documents/pdf?format=TICKET_80` |
| Botón "Imprimir A4" | N/A | `GET /api/v1/sales/{id}/documents/pdf?format=A4` |
| Botón "Anular Venta" | Cambia estado local a `ANULADA` | `POST /api/v1/sales/{id}/cancel` con `{ reason: "..." }` |
| Corrección de Pago | N/A | `POST /api/v1/sales/{id}/payments/{paymentId}/corrections` |

---

### 2.6. Módulo de Cotizaciones (`src/features/quotations/`)

| Archivo / Componente Frontend | Implementación Actual | Endpoint Real MS-03 |
|---|---|---|
| `store.ts` (`useQuotations`) | Array en storage local | `GET /api/v1/quotations?branchId={}&status={}` |
| Formulario Cotización | Crea objeto con ID ficticio | `POST /api/v1/quotations` (asigna correlativo automático) |
| `conversion.tsx` (Convertir a Venta) | Modifica storage y crea venta local | `POST /api/v1/quotations/{id}/convert-to-sale` con `Idempotency-Key` |
| Imprimir Cotización | N/A | `GET /api/v1/quotations/{id}/documents/pdf` |

---

### 2.7. Módulo de Reportes (`src/features/reports/sales-report.tsx`)

| Componente Visual | Cálculo Actual en Frontend | Endpoint Real MS-03 |
|---|---|---|
| Tarjetas KPI (Día, Mes, Ticket Promedio, Cantidad) | `.filter()` sobre array local | `GET /api/v1/reports/sales/summary?branchId={}&from={}&to={}` |
| Gráfico de Tendencia Diaria | Bucle de 30 días calculando suma local | `GET /api/v1/reports/sales/daily?branchId={}&from={}&to={}` |
| Gráfico por Tipo de Comprobante | Conteo local por `NOTA`, `BOLETA`, `FACTURA` | `GET /api/v1/reports/sales/by-document-type` |
| Gráfico Anillo de Estados | Conteo local de `EMITIDA` vs `ANULADA` | `GET /api/v1/reports/sales/by-status` |
| Gráfico Barras por Sucursal | Reducción local por `branchId` | `GET /api/v1/reports/sales/by-branch` |
| Botón Exportar a Excel | N/A | `GET /api/v1/reports/sales/excel?branchId={}&from={}&to={}` |
