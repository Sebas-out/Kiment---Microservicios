# KIMENTS POS — Especificación de Contratos Externos
## Integración de MS-03 con Auth, Catálogo/Inventario y Facturación

---

## 1. Contrato con MS-01: Auth Service

### 1.1. Verificación Criptográfica JWT (RS256)
* **Endpoint de Claves:** `GET /api/v1/auth/jwks`
* **Formato del Token:** JWT firmado con clave RSA 2048 bits.
* **Claims Verificados en MS-03:**
  * `iss`: Emisor exacto configurado (`AUTH_ISSUER`, por ejemplo `https://kiments-auth-service`). No se admite equiparación permisiva http/https.
  * `aud`: Audiencia esperada (`AUTH_AUDIENCE`, por ejemplo `kiments-api,kiments-auth`).
  * `sub`: UUID del usuario autenticado.
  * `role`: Rol del usuario (`ADMIN`, `VENTAS`, `ALMACEN`, `VENTAS_ALMACEN`).
  * `permissions`: Lista de cadenas de permisos RBAC concedidos al usuario.
  * `branch_id`: UUID de la sucursal asignada. Obligatorio para roles operativos (`VENTAS`); debe ser `null` para el rol `ADMIN`.
  * `family_id`: Identificador de la sesión activa en Auth.

### 1.2. Validación Remota de Sesión Activa
* **Endpoint:** `GET /api/v1/auth/me`
* **Cabecera:** `Authorization: Bearer <token_del_usuario>`
* **Comportamiento ante caídas:**
  * Si Auth responde `401 Unauthorized`: Rechazo inmediato (`SESSION_INVALID`).
  * Si Auth experimenta timeout o caída (5xx, Connection Refused): MS-03 responde `503 Service Unavailable` (`AUTH_SERVICE_UNAVAILABLE`). Bajo ninguna circunstancia se asume una sesión caída como válida.

### 1.3. Propuesta de Contrato Pendiente para Auth Service
**Problema Detectado:**
En `kiments-auth-service`, los endpoints:
* `GET /api/v1/branches`
* `GET /api/v1/branches/{id}`
tienen la restricción:
```java
@PreAuthorize("hasRole('ADMIN') and hasAuthority('BRANCH_READ')")
```
Esto impide que los cajeros operativos (`VENTAS`) puedan consultar el nombre y tipo de su propia sucursal o que un administrador sin rol súper-admin vea el directorio comercial.

**Solución Propuesta en Auth Service:**
Agregar un endpoint accesible para cualquier usuario autenticado:
* **Ruta:** `GET /api/v1/branches/directory`
* **Seguridad:** `@PreAuthorize("isAuthenticated()")`
* **Respuesta:**
  ```json
  [
    {
      "id": "521c9f1d-624d-4fe5-8c70-9b43396059b2",
      "code": "SUC-01",
      "name": "Sucursal San Carlos",
      "city": "Lima",
      "branchType": "VENTA",
      "enabled": true
    }
  ]
  ```

---

## 2. Contrato con MS-02: Catálogo e Inventario Service

### 2.1. Consulta de Catálogo y Variantes (Existente)
* **Endpoint:** `GET /api/v1/variants/{id}?branchId={branchId}`
* **Seguridad:** `@PreAuthorize("hasAuthority('PRODUCT_READ')")`
* **Uso en MS-03:** `SaleCalculationService` consulta este endpoint para obtener el snapshot inmutable (nombre, SKU, color, talla, precio normal y precio mayorista) sin confiar en los precios enviados por el navegador.

---

### 2.2. Contrato de Escritura Crítico: Descuento Atómico de Stock (PENDIENTE EN MS-02)

Para garantizar consistencia de inventario en ventas POS sin acoplamiento de base de datos, MS-02 debe implementar el siguiente contrato:

#### Método y Ruta
`POST /api/v1/stock/sales/deduct`

#### Cabeceras Requeridas
* `Authorization: Bearer <token>`
* `Idempotency-Key: <uuid_o_identificador_de_confirmacion>`
* `X-Correlation-Id: <uuid_de_trazabilidad>`

#### Cuerpo de la Solicitud (`SaleStockDeductionRequest`)
```json
{
  "saleId": "9a1c9f1d-624d-4fe5-8c70-9b43396059b1",
  "branchId": "521c9f1d-624d-4fe5-8c70-9b43396059b2",
  "referenceCode": "ORD-20261129-847291",
  "reason": "Venta en tienda física",
  "items": [
    {
      "variantId": "44444444-4444-4444-4444-444444444401",
      "quantity": 2
    },
    {
      "variantId": "44444444-4444-4444-4444-444444444402",
      "quantity": 1
    }
  ]
}
```

#### Requisitos de Implementación en MS-02:
1. **Atómico:** Descuenta todas las líneas o ninguna (*all-or-nothing*).
2. **Bloqueo Pesimista Ordenado:** Adquirir bloqueos sobre los saldos de inventario (`stock_balances`) ordenados determinísticamente por `variant_id` para evitar *deadlocks* bajo alta concurrencia.
3. **Validación de Existencias:** Si alguna variante carece de existencias en la sucursal (`quantity < item.quantity`), revierte la transacción y retorna `409 Conflict` detallando los productos sin stock.
4. **Trazabilidad:** Registra una operación de inventario con tipo `SALE_OUT`, `reference_type = 'SALE'`, `reference_id = saleId`.
5. **Idempotencia:** Si se repite la solicitud con la misma `Idempotency-Key`, MS-02 debe responder `200 OK` con el mismo resultado sin descontar stock nuevamente.

#### Respuesta Exitosa (200 OK)
```json
{
  "operationId": "fa1c9f1d-624d-4fe5-8c70-9b43396059c5",
  "saleId": "9a1c9f1d-624d-4fe5-8c70-9b43396059b1",
  "status": "DEDUCTED",
  "processedAt": "2026-11-29T20:45:00Z"
}
```

---

### 2.3. Contrato de Devolución de Stock por Anulación (PENDIENTE EN MS-02)

#### Método y Ruta
`POST /api/v1/stock/sales/return`

#### Cabeceras Requeridas
* `Authorization: Bearer <token>`
* `Idempotency-Key: <uuid_de_anulacion>`

#### Cuerpo de la Solicitud (`SaleStockReturnRequest`)
```json
{
  "saleId": "9a1c9f1d-624d-4fe5-8c70-9b43396059b1",
  "branchId": "521c9f1d-624d-4fe5-8c70-9b43396059b2",
  "referenceCode": "NV01-00000120",
  "reason": "Anulación de venta por desistimiento del cliente",
  "items": [
    {
      "variantId": "44444444-4444-4444-4444-444444444401",
      "quantity": 2
    }
  ]
}
```

#### Requisitos en MS-02:
1. Incrementa los saldos correspondientes en la sucursal.
2. Registra la operación de inventario con tipo `SALE_RETURN`.
3. Valida no devolver una cantidad mayor a la descontada en la venta original.

---

## 3. Contrato Futuro con MS-04: Facturación Electrónica Service

Cuando se implemente el microservicio de Facturación, este administrará:
1. Certificados digitales y claves SOL de SUNAT.
2. Series fiscales electrónicas (`BOLETA`, `FACTURA`, `NC_BOLETA`, `NC_FACTURA`).
3. Generación de XML UBL 2.1, firma digital y envío al WebService de SUNAT.
4. Generación del CDR y PDF con código QR fiscal.

### Flujo de Emisión Fiscal desde Venta Comercial
1. El cajero confirma la venta en MS-03 seleccionando `BOLETA` o `FACTURA`.
2. MS-03 invoca a Facturación:
   * **Ruta:** `POST /api/v1/invoices/emit`
   * **Payload:** Detalle comercial, snapshots del cliente con RUC/DNI, desglose de impuestos e importes.
3. Facturación emite el documento fiscal y retorna `invoiceId`, serie/número fiscal, `hashCdr` y código QR.
4. Si posteriormente una NOTA_DE_VENTA interna es convertida a Factura en ventanilla:
   * **No crea otra venta comercial.**
   * **No vuelve a cobrar ni descuenta stock dos veces.**
   * Vincula el documento fiscal a la venta comercial preexistente garantizando trazabilidad total.
