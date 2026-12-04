# Ejemplos de Peticiones HTTP - KIMENTS POS MS-03

Colección de ejemplos con comandos `curl` y cuerpos JSON listos para probar los endpoints de MS-03 (`http://localhost:8083`).

> **Nota:** Todos los endpoints protegidos requieren la cabecera `Authorization: Bearer <TOKEN_JWT>` emitido por MS-01 (Auth Service).

---

## 1. Clientes (`/api/v1/customers`)

### 1.1. Obtener Cliente Genérico del Sistema
```bash
curl -X GET "http://localhost:8083/api/v1/customers/generic" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Accept: application/json"
```

**Respuesta 200 OK:**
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
  "isGeneric": true,
  "createdAt": "2026-11-29T00:00:00Z",
  "updatedAt": "2026-11-29T00:00:00Z",
  "version": 0
}
```

### 1.2. Crear Cliente Identificado (DNI)
```bash
curl -X POST "http://localhost:8083/api/v1/customers" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Juan Carlos Pérez Quispe",
    "documentType": "DNI",
    "documentNumber": "74859612",
    "phone": "987654321",
    "email": "juan.perez@example.com",
    "address": "Av. Larco 456, Miraflores, Lima"
  }'
```

### 1.3. Crear Cliente Rápido por Celular (POS Checkout)
```bash
curl -X POST "http://localhost:8083/api/v1/customers/quick" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "María Gómez",
    "phone": "912345678"
  }'
```

### 1.4. Buscar Clientes con Paginación
```bash
curl -X GET "http://localhost:8083/api/v1/customers?query=Perez&documentType=DNI&page=0&size=10" \
  -H "Authorization: Bearer $TOKEN"
```

---

## 2. Métodos de Pago y Configuración POS

### 2.1. Listar Métodos de Pago Activos
```bash
curl -X GET "http://localhost:8083/api/v1/payment-methods?enabledOnly=true" \
  -H "Authorization: Bearer $TOKEN"
```

### 2.2. Agregar Cuenta Bancaria a Método de Pago
```bash
curl -X POST "http://localhost:8083/api/v1/payment-methods/33333333-3333-3333-3333-333333333334/accounts" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "label": "BCP Soles Corriente",
    "accountNumber": "191-12345678-0-99",
    "holder": "KIMENTS PERU S.A.C."
  }'
```

### 2.3. Configurar Requisitos por Sucursal (Exigir Código de Operación en Yape/Plin)
```bash
curl -X PUT "http://localhost:8083/api/v1/branches/b0a80123-8c45-1234-818c-123456789abc/payment-method-settings" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '[
    {
      "paymentMethodId": "33333333-3333-3333-3333-333333333332",
      "enabled": true,
      "requireOperationCode": true,
      "requireOperationDate": false,
      "requireOperationTime": false
    }
  ]'
```

### 2.4. Obtener Opciones de Pago para Terminal POS
```bash
curl -X GET "http://localhost:8083/api/v1/pos/payment-options?branchId=b0a80123-8c45-1234-818c-123456789abc" \
  -H "Authorization: Bearer $TOKEN"
```

---

## 3. Series Comerciales (`/api/v1/series`)

### 3.1. Listar Series Disponibles
```bash
curl -X GET "http://localhost:8083/api/v1/series" \
  -H "Authorization: Bearer $TOKEN"
```

### 3.2. Crear Nueva Serie de Nota de Venta para Sucursal 02
```bash
curl -X POST "http://localhost:8083/api/v1/series" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "code": "NV02",
    "documentType": "NOTA_DE_VENTA",
    "branchId": "b0a80123-8c45-1234-818c-123456789abd",
    "description": "Serie interna Sucursal Norte",
    "isDefault": false
  }'
```

---

## 4. Cotizaciones (`/api/v1/quotations`)

### 4.1. Crear Cotización
```bash
curl -X POST "http://localhost:8083/api/v1/quotations" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "branchId": "b0a80123-8c45-1234-818c-123456789abc",
    "customerId": "c1a80123-8c45-1234-818c-111111111111",
    "daysValid": 7,
    "discount": 10.00,
    "notes": "Precios especiales válidos hasta el viernes",
    "items": [
      {
        "variantId": "a0a80123-8c45-1234-818c-987654321fed",
        "quantity": 3
      }
    ]
  }'
```

### 4.2. Convertir Cotización a Venta
```bash
curl -X POST "http://localhost:8083/api/v1/quotations/99999999-8c45-1234-818c-999999999999/convert" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "seriesCode": "NV01",
    "payments": [
      {
        "paymentMethodId": "33333333-3333-3333-3333-333333333331",
        "amount": 250.00
      }
    ]
  }'
```

---

## 5. Ventas y Cobro POS (`/api/v1/sales`)

### 5.1. Previsualizar Venta (Cálculo exacto de totales y distribución de descuentos)
```bash
curl -X POST "http://localhost:8083/api/v1/sales/preview" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "customerId": "00000000-0000-0000-0000-000000000001",
    "branchId": "b0a80123-8c45-1234-818c-123456789abc",
    "globalDiscount": 5.00,
    "items": [
      {
        "variantId": "a0a80123-8c45-1234-818c-987654321fed",
        "quantity": 2,
        "discount": 0.00
      },
      {
        "variantId": "a0a80123-8c45-1234-818c-987654321fee",
        "quantity": 1,
        "discount": 0.00
      }
    ]
  }'
```

### 5.2. Crear Borrador de Venta (`POST /api/v1/sales/draft`)
```bash
curl -X POST "http://localhost:8083/api/v1/sales/draft" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "customerId": "00000000-0000-0000-0000-000000000001",
    "branchId": "b0a80123-8c45-1234-818c-123456789abc",
    "globalDiscount": 0.00,
    "items": [
      {
        "variantId": "a0a80123-8c45-1234-818c-987654321fed",
        "quantity": 2,
        "discount": 0.00
      }
    ]
  }'
```

### 5.3. Confirmar y Cobrar Venta con Idempotencia
```bash
curl -X POST "http://localhost:8083/api/v1/sales/c0a80123-8c45-1234-818c-456789abcdef/confirm" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: pos-tx-20261129-caja01-0001" \
  -H "Content-Type: application/json" \
  -d '{
    "seriesCode": "NV01",
    "payments": [
      {
        "paymentMethodId": "33333333-3333-3333-3333-333333333331",
        "amount": 100.00,
        "amountReceived": 100.00
      },
      {
        "paymentMethodId": "33333333-3333-3333-3333-333333333332",
        "amount": 50.00,
        "operationCode": "YAP-884920"
      }
    ]
  }'
```

### 5.4. Corregir Registro de Pago de una Venta
```bash
curl -X POST "http://localhost:8083/api/v1/sales/c0a80123-8c45-1234-818c-456789abcdef/payments/p0a80123-8c45-1234-818c-123456789aaa/correct" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "newPaymentMethodId": "33333333-3333-3333-3333-333333333333",
    "newOperationCode": "PLIN-994102",
    "newReference": null,
    "reason": "El cliente pagó con Plin y el cajero seleccionó Yape por error"
  }'
```

### 5.5. Anular Venta Confirmada
```bash
curl -X POST "http://localhost:8083/api/v1/sales/c0a80123-8c45-1234-818c-456789abcdef/cancel" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "reason": "Devolución total de mercadería solicitada por el cliente"
  }'
```

---

## 6. Documentos PDF (`/api/v1/documents`)

### 6.1. Descargar Ticket Térmico 80mm de Venta
```bash
curl -X GET "http://localhost:8083/api/v1/documents/sales/c0a80123-8c45-1234-818c-456789abcdef/ticket" \
  -H "Authorization: Bearer $TOKEN" \
  -o ticket_venta.pdf
```

### 6.2. Descargar Cotización en Formato A4
```bash
curl -X GET "http://localhost:8083/api/v1/documents/quotations/99999999-8c45-1234-818c-999999999999/pdf" \
  -H "Authorization: Bearer $TOKEN" \
  -o cotizacion_a4.pdf
```

---

## 7. Reportes Comerciales y Exportación Excel (`/api/v1/reports`)

### 7.1. Resumen de Ventas en Rango de Fechas
```bash
curl -X GET "http://localhost:8083/api/v1/reports/sales/summary?from=2026-11-01&to=2026-11-29" \
  -H "Authorization: Bearer $TOKEN"
```

**Respuesta 200 OK:**
```json
{
  "totalAmount": 15420.50,
  "netAmount": 13068.22,
  "taxAmount": 2352.28,
  "totalDiscount": 450.00,
  "totalSalesCount": 142,
  "confirmedSalesCount": 138,
  "canceledSalesCount": 4,
  "averageTicket": 111.74,
  "from": "2026-11-01T00:00:00-05:00",
  "to": "2026-11-29T23:59:59.999-05:00"
}
```

### 7.2. Exportar Detalle de Ventas a Excel
```bash
curl -X GET "http://localhost:8083/api/v1/reports/sales/export/excel?from=2026-11-01&to=2026-11-29" \
  -H "Authorization: Bearer $TOKEN" \
  -o reporte_ventas_noviembre.xlsx
```
*(Genera libro Excel `.xlsx` formateado, con 2 pestañas: "Resumen Comercial" y "Detalle de Ventas", con protección anti-fórmula).*
