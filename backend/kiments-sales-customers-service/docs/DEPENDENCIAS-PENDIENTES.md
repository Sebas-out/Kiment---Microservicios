# Dependencias Pendientes de Integración - KIMENTS POS MS-03

Este documento detalla exhaustivamente las dependencias externas que deben ser implementadas en **MS-01 (Auth Service)** y **MS-02 (Catalog & Inventory Service)**, así como el estado de **MS-04 (Billing Service)**, para habilitar el ciclo operativo completo de ventas en un entorno de producción real.

---

## 1. Resumen Ejecutivo de Bloqueos

| Servicio | Dependencia / Endpoint Faltante | Impacto en MS-03 | Solución Provisional en MS-03 |
| :--- | :--- | :--- | :--- |
| **MS-02 (Inventario)** | `POST /api/v1/stock/sales/deduct` | **CRÍTICO**: No es posible descontar existencias físicas reales durante la confirmación de la venta. | `InventoryClientAdapter` retorna error HTTP 503 con código `INVENTORY_CONTRACT_UNAVAILABLE`. La venta queda en estado recuperable `CONFIRMING`/`DRAFT`. |
| **MS-02 (Inventario)** | `POST /api/v1/stock/sales/return` | **CRÍTICO**: No es posible reingresar stock físico al anular una venta confirmada. | `InventoryClientAdapter` simula la llamada y lanza `INVENTORY_CONTRACT_UNAVAILABLE`. La anulación no completa el retorno físico real. |
| **MS-01 (Auth)** | `GET /api/v1/branches/directory` (o `GET /api/v1/branches` accesible para cajeros) | **MEDIO**: Los cajeros (`ROLE_VENTAS`) no pueden consultar nombres ni estado de sucursales porque `GET /api/v1/branches` exige `ROLE_ADMIN + BRANCH_READ`. | MS-03 valida el `branch_id` del token JWT y el objeto `/auth/me`, pero no puede desplegar la lista visual de sucursales al cajero. |
| **MS-01 (Auth)** | Emisión de nuevos permisos de ventas en JWT (`SALE_READ`, `SALE_CANCEL`, `QUOTATION_READ`, etc.) | **MEDIO**: Los permisos actuales de Auth solo incluyen `SALE_CREATE`, `QUOTATION_CREATE`, `CUSTOMER_READ`, `CUSTOMER_WRITE`. | MS-03 implementa soporte para los permisos actuales y deja configurada la matriz de seguridad con fallbacks para los nuevos permisos una vez que Auth los agregue al enum `Permission`. |
| **MS-04 (Facturación)** | Servicio completo de Facturación Electrónica SUNAT | **BAJO (Diseño)**: El servicio aún no existe. | MS-03 rechaza intentos de emisión fiscal con código `BILLING_SERVICE_UNAVAILABLE` y restringe series comerciales a `NOTA_DE_VENTA` y `COTIZACION`. |

---

## 2. Especificación de Cambios Requeridos en MS-02 (Catalog & Inventory)

### 2.1. Descuento de Stock por Venta (`POST /api/v1/stock/sales/deduct`)

* **Ubicación en MS-02 sugerida:** `com.kiments.cataloginventory.stock.controller.StockController`
* **Seguridad:** Requiere token JWT válido con scope o permiso de sistema / `SALE_CREATE`.

#### Contrato HTTP

```http
POST /api/v1/stock/sales/deduct HTTP/1.1
Host: localhost:8082
Authorization: Bearer <jwt_token>
Content-Type: application/json
Idempotency-Key: <sale_id>

{
  "saleId": "c0a80123-8c45-1234-818c-456789abcdef",
  "branchId": "b0a80123-8c45-1234-818c-123456789abc",
  "reason": "Venta POS NV01-00000042",
  "items": [
    {
      "variantId": "a0a80123-8c45-1234-818c-987654321fed",
      "quantity": 2
    },
    {
      "variantId": "a0a80123-8c45-1234-818c-987654321fee",
      "quantity": 1
    }
  ]
}
```

#### Respuestas Esperadas

* **200 OK**:
  ```json
  {
    "movementId": "d0a80123-8c45-1234-818c-555555555555",
    "status": "DEDUCTED",
    "saleId": "c0a80123-8c45-1234-818c-456789abcdef",
    "processedAt": "2026-11-29T20:00:00Z"
  }
  ```
* **409 Conflict** (`INSUFFICIENT_STOCK`):
  ```json
  {
    "type": "https://api.kiments.com/errors/insufficient-stock",
    "title": "Stock Insuficiente",
    "status": 409,
    "detail": "No hay stock suficiente para la variante a0a80123-8c45-1234-818c-987654321fed. Disponible: 1, Solicitado: 2",
    "variantId": "a0a80123-8c45-1234-818c-987654321fed",
    "available": 1,
    "requested": 2
  }
  ```

---

### 2.2. Reingreso de Stock por Anulación (`POST /api/v1/stock/sales/return`)

* **Ubicación en MS-02 sugerida:** `com.kiments.cataloginventory.stock.controller.StockController`

#### Contrato HTTP

```http
POST /api/v1/stock/sales/return HTTP/1.1
Host: localhost:8082
Authorization: Bearer <jwt_token>
Content-Type: application/json
Idempotency-Key: return-<sale_id>

{
  "saleId": "c0a80123-8c45-1234-818c-456789abcdef",
  "branchId": "b0a80123-8c45-1234-818c-123456789abc",
  "reason": "Anulación de venta NV01-00000042 por cancelación de cliente",
  "items": [
    {
      "variantId": "a0a80123-8c45-1234-818c-987654321fed",
      "quantity": 2
    }
  ]
}
```

#### Respuestas Esperadas

* **200 OK**:
  ```json
  {
    "movementId": "e0a80123-8c45-1234-818c-666666666666",
    "status": "RETURNED",
    "saleId": "c0a80123-8c45-1234-818c-456789abcdef",
    "processedAt": "2026-11-29T20:10:00Z"
  }
  ```

---

## 3. Especificación de Cambios Requeridos en MS-01 (Auth Service)

### 3.1. Endpoint de Directorio de Sucursales para Personal Operativo

Actualmente en MS-01:
```java
// BranchController.java actual
@PreAuthorize("hasRole('ADMIN') and hasAuthority('BRANCH_READ')")
@GetMapping
public ResponseEntity<PageResponse<BranchResponse>> getAll(...)
```

**Problema:**
Un usuario con `ROLE_VENTAS` (cajero o supervisor) no tiene `ROLE_ADMIN`, por lo que recibe HTTP 403 Forbidden al intentar conocer el nombre, dirección o estado de su propia sucursal o de las sucursales del sistema.

**Propuesta de Solución en MS-01:**
Crear un endpoint ligero de solo lectura para usuarios autenticados:

```http
GET /api/v1/branches/directory HTTP/1.1
Host: localhost:8080
Authorization: Bearer <jwt_token>
```

* **Seguridad en MS-01:** `@PreAuthorize("isAuthenticated()")`
* **Respuesta 200 OK:**
  ```json
  [
    {
      "id": "b0a80123-8c45-1234-818c-123456789abc",
      "code": "SUC-01",
      "name": "Sucursal Principal - Tienda Centro",
      "type": "VENTA",
      "enabled": true,
      "address": "Av. Garcilaso de la Vega 1348, Lima"
    },
    {
      "id": "b0a80123-8c45-1234-818c-123456789abd",
      "code": "SUC-02",
      "name": "Sucursal Norte - Mixto",
      "type": "MIXTO",
      "enabled": true,
      "address": "Av. Alfredo Mendiola 3698, Los Olivos"
    }
  ]
  ```

---

### 3.2. Incorporación de Permisos Granulares de Ventas

En el enum `com.kiments.auth.domain.Permission` de MS-01, incorporar:

1. `SALE_READ`: Para consultar historial de ventas sin capacidad de emitir ventas nuevas.
2. `SALE_CANCEL`: Para permitir la anulación de comprobantes comerciales existentes.
3. `SALE_CORRECT_PAYMENT`: Para corregir métodos o referencias de pago mal registradas.
4. `QUOTATION_READ`: Para listar cotizaciones sin permiso de creación.
5. `SERIES_MANAGE`: Para configurar y crear series comerciales.

Una vez agregados a los roles correspondientes (e.g. `ROLE_ADMIN`, `ROLE_SUPERVISOR_VENTAS`), los tokens JWT incluirán estos permisos en el claim `permissions`.

---

## 4. Estado de MS-04 (Facturación Electrónica)

* **Estado:** Pendiente de desarrollo (Microservicio MS-04).
* **Comportamiento en MS-03:**
  * Las ventas se emiten exclusivamente con comprobantes comerciales internos (`NOTA_DE_VENTA`).
  * Si se intenta registrar o solicitar un comprobante fiscal (`BOLETA`, `FACTURA`), MS-03 intercepta la solicitud y retorna:
    ```json
    {
      "type": "https://api.kiments.com/errors/billing-service-unavailable",
      "title": "Servicio de Facturación no disponible",
      "status": 503,
      "detail": "La emisión de comprobantes fiscales (BOLETA/FACTURA) requiere el microservicio de facturación electrónica MS-04, actualmente en fase de implementación.",
      "code": "BILLING_SERVICE_UNAVAILABLE"
    }
    ```
