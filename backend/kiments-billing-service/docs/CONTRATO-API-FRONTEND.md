# Contrato de API para Frontend / Next.js BFF — MS-04 Facturación Electrónica

> **Puerto Local:** `http://localhost:8084`
> **OpenAPI / Swagger UI (perfil local):** `http://localhost:8084/swagger-ui.html` | `/v3/api-docs`
> **Zona horaria de negocio:** `America/Lima` (persistencia en UTC, fechas de negocio `issueDate` en `America/Lima`).

---

## 1. Convenciones Globales y Discrepancias Resueltas con Frontend

### 1.1. Mapeo de Empresa (`src/features/company/store.ts` y `company.tsx`)
El frontend actual define 3 campos de nombre: `legalName`, `tradeName`, `businessName`. En SUNAT UBL 2.1:
- **`businessName` → Razón social jurídica oficial (`cbc:RegistrationName`)**: Obligatorio.
- **`tradeName` → Nombre comercial (`cac:PartyName/cbc:Name`)**: Obligatorio.
- **`legalName` → Nombre legal corto (opcional)**: Si se omite, toma `tradeName` para compatibilidad.
- **Regla anti-error:** MS-04 rechaza con `400 RUC_IN_NAME_FIELD` si se envía un RUC de 11 dígitos dentro de `businessName`, `legalName` o `tradeName`.
- **Logo:** En lugar de persistir un Data URI gigante en `sessionStorage`, enviar el archivo binario vía `POST /api/v1/company/logo` (`multipart/form-data`, campo `file`). `GET /api/v1/company` devuelve `hasLogo`, `logoContentType`, `logoChecksumSha256`.
- **`accountId` del navegador:** Ignorado. MS-04 administra una empresa emisora principal única sin multitenancy innecesario.

### 1.2. Configuración SUNAT (`sunatSchema` en `store.ts`)
- **`environment`**: `BETA` (default) o `PRODUCCION`.
- **`integrationMode`**: `SIMULADO` (adaptador local, **nunca** emite CDR SUNAT) o `REAL` (SOAP oficial SEE del Contribuyente).
- **Campos no aplicables a SOAP (`tokenUrl`, `cpeUrl`, `clientId`, `clientSecret`)**: Se conservan encriptados/validados solo como metadata opcional para futura extensión de APIs REST OAuth2 (GRE), pero **no se usan** en emisión SOAP de Factura/Boleta.
- **Anti-SSRF:** Los endpoints SUNAT efectivos (`effectiveBillUrl`, `effectiveConsultUrl`) los resuelve el servidor según `environment` contra hosts oficiales `*.sunat.gob.pe`. Cualquier intento de configurar URLs arbitrarias es rechazado (`400 UNTRUSTED_SUNAT_HOST`).
- **Secretos:** `solPassword`, `clientSecret` y el archivo `.pfx/.p12` / `certificatePassword` **nunca** se devuelven en `GET`. Se exponen `hasSolPassword`, `hasClientSecret`, `hasActiveCertificate`. Omitir un secreto en `PUT /api/v1/sunat/config` conserva el existente.

### 1.3. Series (`src/features/billing/series-store.ts` y `series.tsx`)
- **`NOTA` (`NOTA_DE_VENTA`) y `COTIZACION`** permanecen exclusivamente en **MS-03** (`/api/v1/numbering/series`).
- **`FACTURA`, `BOLETA`, `NC_FACTURA`, `NC_BOLETA`, `ND_FACTURA`, `ND_BOLETA`** residen en **MS-04** (`/api/v1/fiscal-series`).
- **Discrepancia corregida:** El frontend validaba `/^[A-Z][A-Z0-9-]{1,11}$/`, pero SUNAT exige exactamente **4 caracteres**: `^F[A-Z0-9]{3}$` (Facturas/NC/ND de Factura) y `^B[A-Z0-9]{3}$` (Boletas/NC/ND de Boleta).

### 1.4. Formato de Errores (`ProblemDetail` RFC 7807)
```json
{
  "type": "urn:kiments:error:validation_error",
  "title": "VALIDATION_ERROR",
  "status": 400,
  "detail": "Los datos enviados no cumplen las validaciones requeridas",
  "instance": "/api/v1/company",
  "code": "VALIDATION_ERROR",
  "timestamp": "2026-12-01T21:50:00Z",
  "correlationId": "f1e2d3c4-...",
  "fieldErrors": [
    { "field": "ruc", "message": "El RUC debe tener exactamente 11 dígitos numéricos" }
  ]
}
```

---

## 2. Endpoints de Empresa y Sucursales

### `GET /api/v1/company` | `POST /api/v1/company` | `PATCH /api/v1/company`
```json
// POST /api/v1/company (201 Created)
{
  "ruc": "20601234567",
  "businessName": "KIMENTS PERU S.A.C.",
  "legalName": "KIMENTS",
  "tradeName": "KIMENTS.PE",
  "email": "facturacion@kiments.pe",
  "phone": "+51 999 888 777",
  "address": "Av. República de Panamá 3540, San Isidro",
  "department": "15",
  "province": "1501",
  "district": "150131",
  "ubigeo": "150131",
  "establishment": "0000",
  "electronicEnabled": true
}
```
```json
// Respuesta 200/201
{
  "id": "11111111-1111-1111-1111-111111111111",
  "ruc": "20601234567",
  "businessName": "KIMENTS PERU S.A.C.",
  "legalName": "KIMENTS",
  "tradeName": "KIMENTS.PE",
  "email": "facturacion@kiments.pe",
  "phone": "+51 999 888 777",
  "address": "Av. República de Panamá 3540, San Isidro",
  "department": "15",
  "province": "1501",
  "district": "150131",
  "ubigeo": "150131",
  "establishment": "0000",
  "electronicEnabled": true,
  "hasLogo": false,
  "logoContentType": null,
  "logoChecksumSha256": null,
  "createdAt": "2026-12-01T21:40:00Z",
  "updatedAt": "2026-12-01T21:40:00Z",
  "version": 0
}
```
- `POST /api/v1/company/logo`: `multipart/form-data` con parámetro `file` (PNG/JPEG/WebP, máx. 1.5 MB).
- `GET /api/v1/company/logo`: devuelve bytes de imagen con `Content-Type` detectado.

### `GET /api/v1/branches/{branchId}/fiscal-settings` | `PUT /api/v1/branches/{branchId}/fiscal-settings`
```json
// PUT /api/v1/branches/{branchId}/fiscal-settings
{
  "sunatEstablishmentCode": "0001",
  "fiscalAddress": "Jr. Gamarra 540, La Victoria",
  "ubigeo": "150115",
  "billingEnabled": true
}
```

---

## 3. Endpoints de Configuración SUNAT y Certificados

### `GET /api/v1/sunat/config` | `PUT /api/v1/sunat/config`
```json
// PUT /api/v1/sunat/config
{
  "environment": "BETA",
  "integrationMode": "REAL",
  "enabled": true,
  "solUser": "MODDATOS",
  "solPassword": "MODDATOS",
  "clearSolPassword": false,
  "igvRate": 18.00,
  "boletaDispatchMode": "INDIVIDUAL",
  "expectedVersion": 0
}
```
```json
// Respuesta 200 OK (sin secretos)
{
  "id": "22222222-2222-2222-2222-222222222222",
  "companyId": "11111111-1111-1111-1111-111111111111",
  "environment": "BETA",
  "integrationMode": "REAL",
  "enabled": true,
  "solUser": "MODDATOS",
  "hasSolPassword": true,
  "igvRate": 18.00,
  "boletaDispatchMode": "INDIVIDUAL",
  "effectiveBillUrl": "https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService",
  "effectiveConsultUrl": null,
  "billUrl": null,
  "consultUrl": null,
  "clientId": null,
  "hasClientSecret": false,
  "tokenUrl": null,
  "cpeUrl": null,
  "productionDeploymentAllowed": false,
  "hasActiveCertificate": true,
  "activeCertificate": {
    "id": "33333333-3333-3333-3333-333333333333",
    "alias": "kiments",
    "originalFilename": "certificado.pfx",
    "sha256Checksum": "...",
    "serialNumber": "...",
    "subjectDn": "CN=...",
    "issuerDn": "CN=...",
    "validFrom": "2026-01-01T00:00:00Z",
    "validUntil": "2027-01-01T00:00:00Z",
    "active": true,
    "uploadedAt": "2026-12-01T21:41:00Z",
    "uploadedBy": "..."
  },
  "nonApplicableCapabilitiesNote": [ ... ],
  "productionActivatedAt": null,
  "productionActivatedBy": null,
  "createdAt": "2026-12-01T21:40:00Z",
  "updatedAt": "2026-12-01T21:42:00Z",
  "version": 1
}
```

### `POST /api/v1/sunat/certificate`
- `multipart/form-data`: `file` (`.pfx` o `.p12`, máx. 5 MB) + `password` (string).

### `POST /api/v1/sunat/config/test`
```json
// Request
{ "checkRemoteConnectivity": true }
```
Valida empresa, credenciales SOL, certificado vigente, clave AES-256 y, si `checkRemoteConnectivity=true` en modo `REAL`, realiza `GET ?wsdl` al endpoint del ambiente activo **sin enviar comprobantes ficticios**.

---

## 4. Endpoints de Series Fiscales

- `GET /api/v1/fiscal-series?environment=BETA`
- `POST /api/v1/fiscal-series`:
```json
{
  "documentType": "FACTURA",
  "environment": "BETA",
  "seriesCode": "F001",
  "initialNumber": 0,
  "isDefault": true,
  "enabled": true
}
```
- `PATCH /api/v1/fiscal-series/{id}` (permite avanzar `lastNumber`, marcar `isDefault`, cambiar `enabled`; prohíbe cambiar `seriesCode` tras uso y prohíbe retroceder `lastNumber`).
- `PATCH /api/v1/fiscal-series/{id}/status` (`{ "enabled": false }`).

---

## 5. Endpoints de Comprobantes, Bajas y Resúmenes

- `POST /api/v1/invoices/emit` (cabecera `Idempotency-Key`, ver ejemplo en `docs/CONTRATO-MS03.md`).
- `GET /api/v1/invoices?branchId=&documentType=&status=&environment=&saleId=&seriesCode=&query=&fromDate=2026-12-01&toDate=2026-12-01&page=0&size=20`
- `GET /api/v1/invoices/{id}`
- `GET /api/v1/invoices/{id}/status`
- `POST /api/v1/invoices/{id}/reconcile` (consulta CDR/ticket en SUNAT)
- `POST /api/v1/invoices/{id}/retry` (reintenta envío conservando el mismo número y XML)
- `GET /api/v1/invoices/{id}/xml` (`application/xml`)
- `GET /api/v1/invoices/{id}/cdr` (`application/octet-stream` ZIP; `404 CDR_NOT_AVAILABLE` si es simulado o pendiente)
- `GET /api/v1/invoices/{id}/pdf` (`application/pdf` A4 con QR)
- `GET /api/v1/invoices/{id}/ticket` (`application/pdf` 80mm con QR)
- `POST /api/v1/invoices/{id}/void` (`{ "reason": "Error en datos del cliente" }` → `202 Accepted` `VoidCommunicationResponse`)
- `POST /api/v1/summaries/daily` (`{ "referenceDate": "2026-12-01" }` → `202 Accepted` `DailySummaryResponse`)
- `GET /api/v1/summaries/{id}` | `POST /api/v1/summaries/{id}/poll`
- `GET /api/v1/voids/{id}` | `POST /api/v1/voids/{id}/poll`
- `POST /api/v1/credit-notes` → `501 CREDIT_NOTE_NOT_SUPPORTED`


### Recuperación de comprobantes (02/12/2026)
GET `/api/v1/invoices/{id}/recovery` requiere INVOICE_READ y alcance de sucursal.
Devuelve trabajos con jobId, type, status, phase, attempts, requiresAttention,
createdAt, deadlineAt, alertLevel y nextActionAt (null si no está programado).
No devuelve secretos ni mensajes SOAP internos.
POST `/api/v1/invoices/{id}/recovery/{jobId}/reactivate` sin body requiere
ADMIN y SUNAT_CONFIG_MANAGE. Respuesta 200 sin contenido. Solo acepta estado
PAUSED_ATTENTION (409 en otro estado), valida pertenencia (404), registra
auditoría y conserva documento/estado incierto. No está permitido al token técnico.
No interpretar reactivación como autorización para reenviar UNKNOWN.


## Registro de Comprobantes y Excel (2026-12-03)

Se conservan `GET /api/v1/invoices` y su contrato anterior. El módulo Comprobantes usa:

- `GET /api/v1/invoices/register`: página enriquecida con datos comerciales de MS-03.
- `GET /api/v1/invoices/excel`: XLSX con los mismos filtros, todas las páginas y dos hojas (`Detalle Ventas`, `Items Venta`).

Ambos requieren `INVOICE_READ` o ADMIN. Parámetros comunes opcionales:
`branchId` UUID, `customerId` UUID, `sellerId` UUID, `documentType` BOLETA/FACTURA,
`environment` BETA/PRODUCCION, `query` texto, `fromDate`/`toDate` ISO yyyy-MM-dd,
`statusGroup` de la lista permitida siguiente. Register además acepta `page` desde 0 y `size` (1..100).
Sin fechas se usa hoy en America/Lima; una sola fecha aplica a ese día. Rango invertido: 400 INVALID_DATE_RANGE.

| statusGroup | Estados internos incluidos |
| --- | --- |
| PENDING | PENDING, PROCESSING, SENT_PENDING_TICKET, UNKNOWN, VOID_PENDING |
| ACCEPTED | ACCEPTED, ACCEPTED_WITH_OBSERVATIONS |
| REJECTED | REJECTED |
| VOID_PENDING | VOID_PENDING |
| VOIDED | VOIDED |

Omitir statusGroup incluye todos. Un valor desconocido devuelve 400 INVALID_STATUS_GROUP.
La simulación se identifica por `simulated`; nunca implica aceptación real por SUNAT.
El frontend conserva el contexto BETA actual y muestra Hoy por defecto; los periodos calculan fechas de Lima.

La página mantiene los campos de InvoiceResponse y añade `orderSequence`, `orderNumber`, `sellerId`,
`sellerName`, `customerId`, `customerPhone`, `branchName`, `paymentCount`, `saleItems`.
Los datos comerciales se consultan solo por HTTP a MS-03 con el JWT del usuario (también necesita SALE_READ o SALE_CREATE),
sin credenciales técnicas, lecturas entre esquemas ni llamadas HTTP dentro de transacciones JPA.
Cliente/vendedor se resuelven antes de paginar en la BD de Facturación; nunca se filtra solamente la página visible.
No se usa la fecha de venta para excluir ventas antiguas convertidas a comprobante en el periodo actual.

Si MS-03 no responde, el listado sin filtros comerciales conserva los documentos e indica
`metadataUnavailable:true`; no se inventa un vendedor. Los filtros comerciales y el Excel fallan explícitamente
con 503 SALES_DIRECTORY_UNAVAILABLE para evitar resultados o reportes incompletos.
Los filtros comerciales admiten hasta 10 000 ventas candidatas; superarlo devuelve 422 FILTER_TOO_BROAD.
El Excel admite hasta 1000 comprobantes y devuelve 422 EXPORT_TOO_LARGE al superarlos (sin truncar).
Se usa caché solo durante la petición. Para instalaciones de mayor volumen se recomienda un directorio comercial por lote.

Excel: pedido corto (`orderSequence`), fecha/hora de emisión Lima, comprobante/serie/correlativo,
cliente/documento/celular, vendedor/sucursal, cantidades/pagos y montos fiscales del servidor.
Los colores/tallas se obtienen por variantId de los ítems de la venta; no se calculan impuestos en el navegador.
Encabezado azul, filas alternadas, anchos ajustados, encabezado inmovilizado, autofiltro solo sobre datos,
importes numéricos y texto protegido contra fórmulas. Totales separados por estado y simulación;
rechazados, bajas y simulados no se suman como ventas aceptadas reales.

Para activar estos cambios reiniciar MS-04 con el entorno habitual y reiniciar/recargar el frontend.
No hay migraciones, cambios de credenciales ni modificaciones en Auth, Catálogo o Ventas.

El selector visible ofrece Pendiente, Aceptado, Rechazado y De baja. VOID_PENDING permanece como estado interno y filtro compatible; se incluye en Pendiente, nunca en De baja (VOIDED).


## Respuesta y CDR de baja fiscal
`GET /api/v1/invoices/{id}/void-status` conserva los campos anteriores y añade:
`operationCode` (RC/RA), `ticket`, `responseCode`, `hasCdr`, `simulated`.
`operationStatus=ACCEPTED` expresa la aceptación de la baja; `invoiceStatus=VOIDED` es el estado del comprobante.
El resultado de una baja simulada permanece explícitamente identificado y no ofrece un CDR oficial.

`GET /api/v1/invoices/{id}/void-cdr` descarga únicamente el CDR del Resumen Diario (ítem ConditionCode=3)
o Comunicación de Baja vinculado al comprobante. Archivo: `R-{RUC}-{RC/RA}.zip`.
Requiere ADMIN o INVOICE_READ y control de sucursal. Si no existe devuelve 404 VOID_CDR_NOT_AVAILABLE;
nunca sustituye ese archivo por el CDR de emisión. El endpoint existente `/invoices/{id}/cdr` conserva el CDR de emisión.
La respuesta de rechazo también puede tener su propio CDR de baja si SUNAT lo entregó.
