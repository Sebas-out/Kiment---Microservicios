# Contrato de Integración MS-03 (Ventas y Clientes) ↔ MS-04 (Facturación Electrónica)

## 1. Estado Actual y Discrepancias Detectadas en MS-03

Al inspeccionar `C:\Users\Bryan\Downloads\kiments-sales-customers-service`, se detectaron las siguientes discrepancias entre los documentos antiguos y la implementación vigente:

1. **Stub activo en MS-03**: `BillingClientAdapter` tiene la integración deshabilitada (`app.billing.enabled: false`) y, aun activada, lanza `503 BILLING_SERVICE_UNAVAILABLE` ("Integración con MS-04 pendiente de despliegue en servidor"). Por lo tanto, **la integración desde Ventas sigue pendiente en MS-03 hasta que se actualice dicho adaptador**.
2. **`BillingClientPort.BillingEmissionRequest` incompleto**: El récord actual en MS-03 solo envía `saleId`, `documentType`, `seriesCode`, `documentNumber`, `customer*`, `subtotal`, `igv`, `total`. **No incluye**:
   - `branchId` (obligatorio para autorización por sucursal y código de establecimiento SUNAT).
   - `items[]` (SKU, descripción, cantidad, precio unitario, descuento, total por línea; obligatorios para construir `<cac:InvoiceLine>` UBL 2.1).
   - `paymentCondition` / `installments[]` (`Contado` / `Credito` con cuotas para Facturas).
   - `originSaleDocumentNumber` (para trazabilidad cuando se convierte una `NOTA_DE_VENTA`).
3. **Modelo de impuestos en MS-03**: En `Sale` y `SaleItem`, `unitPrice` y `total` son precios finales de venta con IGV incluido, sin columnas de IGV desglosado. MS-04 **nunca suma IGV otra vez** sobre el total comercial de MS-03; extrae el valor venta neto e IGV mediante `BigDecimal` (`total / (1 + igvRate/100)`) conservando exacto el total cobrado.
4. **Falta endpoint de callback en MS-03**: MS-03 define `FiscalStatus` (`NOT_APPLICABLE`, `PENDING_BILLING`, `EMITTED`, `REJECTED`), pero aún no expone un endpoint interno para recibir actualizaciones asíncronas desde MS-04.

---

## 2. Contrato Vigente de Emisión Fiscal: `POST /api/v1/invoices/emit`

### Cabeceras Requeridas
- `Authorization: Bearer <JWT_USUARIO>` **o** `X-Service-Token: <INTERNAL_SERVICE_TOKEN>` (llamada servidor-a-servidor autenticada).
- `Idempotency-Key: <UUID>` (**obligatorio**; misma clave + mismo payload devuelve la operación original; misma clave + payload distinto retorna `409 IDEMPOTENCY_KEY_CONFLICT`).
- `X-Correlation-Id: <UUID>` (opcional, recomendado).
- `Content-Type: application/json`.

### Payload Exacto (`EmitInvoiceRequest`)

```json
{
  "saleId": "9a1c9f1d-624d-4fe5-8c70-9b43396059b1",
  "branchId": "521c9f1d-624d-4fe5-8c70-9b43396059b2",
  "documentType": "FACTURA",
  "seriesCode": null,
  "originSaleDocumentNumber": "NV01-00000042",
  "currencyCode": "PEN",
  "operationTypeCode": "0101",
  "pricesIncludeIgv": true,
  "paymentCondition": "CONTADO",
  "creditPendingAmount": null,
  "installments": [],
  "customer": {
    "documentType": "RUC",
    "documentNumber": "20601234567",
    "name": "SERVICIOS LOGISTICOS S.A.C.",
    "address": "Av. República de Panamá 3540, San Isidro",
    "email": "contacto@servicios.pe"
  },
  "items": [
    {
      "productId": "33333333-3333-3333-3333-333333333301",
      "variantId": "44444444-4444-4444-4444-444444444401",
      "sku": "POLO-NEG-M",
      "description": "Polo Básico Algodón Negro Talla M",
      "unitCode": "NIU",
      "quantity": 2,
      "unitPrice": 59.00,
      "discountAmount": 0.00,
      "lineTotal": 118.00,
      "taxAffectionCode": "10"
    }
  ],
  "expectedTotal": 118.00,
  "asyncDispatch": false
}
```

> **Nota sobre `seriesCode`:** Si se omite o es `null`, MS-04 resuelve automáticamente la serie activa predeterminada para `(company, environment, documentType)`.
> **Nota sobre `originSaleDocumentNumber`:** Cuando se convierte una `NOTA_DE_VENTA` ya confirmada en MS-03, enviar el `saleId` original y el `documentNumber` de la nota (`NV01-00000042`). MS-04 no crea otra venta, no cobra ni toca inventario, y garantiza mediante índice único parcial en BD que un `saleId` no tenga dos comprobantes fiscales activos simultáneos (`409 SALE_ALREADY_HAS_ACTIVE_INVOICE`).

### Respuesta Exitosa (`200 OK` síncrona o `202 Accepted` asíncrona / Resumen Diario)

```json
{
  "id": "e1b2c3d4-0000-4000-8000-000000000001",
  "saleId": "9a1c9f1d-624d-4fe5-8c70-9b43396059b1",
  "originSaleDocumentNumber": "NV01-00000042",
  "branchId": "521c9f1d-624d-4fe5-8c70-9b43396059b2",
  "issuerRuc": "20601234567",
  "issuerBusinessName": "KIMENTS PERU S.A.C.",
  "issuerTradeName": "KIMENTS",
  "issuerEstablishmentCode": "0001",
  "environment": "BETA",
  "integrationMode": "REAL",
  "dispatchMode": "INDIVIDUAL",
  "documentType": "FACTURA",
  "sunatDocTypeCode": "01",
  "seriesCode": "F001",
  "correlativeNumber": 1,
  "fullDocumentNumber": "F001-00000001",
  "issueDate": "2026-12-01",
  "issueTime": "21:45:00",
  "currencyCode": "PEN",
  "paymentCondition": "CONTADO",
  "creditPendingAmount": null,
  "customerDocType": "RUC",
  "customerDocTypeCode": "6",
  "customerDocNumber": "20601234567",
  "customerName": "SERVICIOS LOGISTICOS S.A.C.",
  "customerAddress": "Av. República de Panamá 3540, San Isidro",
  "igvRate": 18.00,
  "taxableAmount": 100.00,
  "discountAmount": 0.00,
  "igvAmount": 18.00,
  "totalAmount": 118.00,
  "amountInWords": "SON CIENTO DIECIOCHO CON 00/100 SOLES",
  "status": "ACCEPTED",
  "simulated": false,
  "hasXml": true,
  "hasCdr": true,
  "xmlSha256": "...",
  "zipSha256": "...",
  "cdrSha256": "...",
  "xmlDigestValue": "...",
  "qrPayload": "20601234567|01|F001|1|18.00|118.00|2026-12-01|6|20601234567|...|...",
  "sunatResponseCode": "0",
  "sunatDescription": "La Factura numero F001-00000001, ha sido aceptada",
  "sunatNotes": [],
  "sunatTicket": null,
  "summaryId": null,
  "voidId": null,
  "acceptedAt": "2026-12-01T21:45:02Z",
  "createdAt": "2026-12-01T21:45:00Z",
  "updatedAt": "2026-12-01T21:45:02Z",
  "version": 1,
  "lines": [...],
  "installments": []
}
```

---

## 3. Contrato de Callback Asíncrono MS-04 → MS-03 (Pendiente en MS-03)

Cuando un comprobante termina su procesamiento asíncrono (`OutboxWorker` / Resumen Diario / Baja / Reconciliación) y `MS03_CALLBACK_ENABLED=true`, MS-04 invoca:

- **Método y Ruta propuesta en MS-03:** `POST /api/v1/internal/sales/{saleId}/fiscal-status`
- **Cabeceras:**
  - `X-Service-Token: <INTERNAL_SERVICE_TOKEN>`
  - `Idempotency-Key: billing-notify-<outbox_job_id>`
- **Body (`FiscalStatusNotification`):**

```json
{
  "invoiceId": "e1b2c3d4-0000-4000-8000-000000000001",
  "saleId": "9a1c9f1d-624d-4fe5-8c70-9b43396059b1",
  "documentType": "FACTURA",
  "fullDocumentNumber": "F001-00000001",
  "fiscalStatus": "ACCEPTED",
  "sunatResponseCode": "0",
  "sunatDescription": "La Factura numero F001-00000001, ha sido aceptada",
  "xmlDigestValue": "abc123...",
  "updatedAt": "2026-12-01T21:45:02Z"
}
```

Mientras MS-03 no implemente este endpoint (`MS03_CALLBACK_ENABLED=false`), MS-04 persiste toda la trazabilidad y MS-03 o el BFF pueden consultar el estado en cualquier momento vía `GET /api/v1/invoices?saleId={saleId}` o `GET /api/v1/invoices/{id}/status`.

---

## 4. Cambios Exactos Requeridos en MS-03 (`kiments-sales-customers-service`)

1. Actualizar `BillingClientPort.BillingEmissionRequest` para incluir `branchId`, `originSaleDocumentNumber`, `pricesIncludeIgv`, `paymentCondition`, `installments`, `items` y `expectedTotal`.
2. Reemplazar el stub de `BillingClientAdapter` por un cliente `RestClient` hacia `${app.billing.base-uri}/api/v1/invoices/emit` propagando `Idempotency-Key` y `Authorization` (o `X-Service-Token`), manejando `200 OK` y `202 Accepted` (`PENDING_BILLING`).
3. En `SaleConfirmationTxService`:
   - Si el comprobante solicitado es `BOLETA`/`FACTURA`, confirmar primero la venta comercial e inventario; si la llamada a MS-04 falla por red/timeout (`503`/`UNKNOWN`), mantener la venta comercial `CONFIRMED` con `fiscalStatus = PENDING_BILLING` (nunca anular la venta ni revertir stock por fallo de SUNAT).
4. Agregar en `SaleController`:
   - `POST /api/v1/sales/{id}/convert-fiscal`: valida que la venta sea `NOTA_DE_VENTA` en estado `CONFIRMED`, valida el cliente (RUC/dirección para Factura; DNI/CE/RUC para Boleta > S/ 700), invoca a MS-04 `POST /api/v1/invoices/emit` con `originSaleDocumentNumber` sin crear otra venta ni descontar stock.
   - `POST /api/v1/internal/sales/{saleId}/fiscal-status`: receptor autenticado e idempotente para actualizar `fiscalStatus` en `sales.sales`.
