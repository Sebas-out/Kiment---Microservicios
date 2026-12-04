# Matriz de Permisos y Lista Precisa de Cambios Pendientes

## 1. Matriz de Permisos de MS-04

MS-04 verifica JWT RS256 emitidos por `kiments-auth-service` (`iss`, `aud`, `sub`, `role`, `permissions`, `branch_id`).
Mientras MS-01 Auth incorpora los permisos granulares nuevos, las rutas administrativas aceptan `ROLE_ADMIN` o el permiso granular correspondiente (nunca se otorga acceso global a cualquier usuario autenticado).

| Operación / Endpoint | Permiso Existente en Auth | Permiso Nuevo Propuesto en Auth | Alcance Sucursal |
|---|---|---|---|
| `GET /api/v1/company`, `/company/logo` | `INVOICE_READ`, `INVOICE_CREATE`, `ROLE_ADMIN` | `COMPANY_MANAGE` | Global |
| `POST/PATCH /api/v1/company`, `POST /company/logo` | `ROLE_ADMIN` | `COMPANY_MANAGE` | Global |
| `GET /api/v1/branches/{branchId}/fiscal-settings` | `INVOICE_READ`, `INVOICE_CREATE`, `ROLE_ADMIN` | `COMPANY_MANAGE` | Validada por `branchId` |
| `PUT /api/v1/branches/{branchId}/fiscal-settings` | `ROLE_ADMIN` | `COMPANY_MANAGE` | Global (Admin) |
| `GET/PUT /api/v1/sunat/config`, `POST /certificate`, `/config/test` | `ROLE_ADMIN` | `SUNAT_CONFIG_MANAGE` | Global |
| Activar `environment=PRODUCCION` | `ROLE_ADMIN` | `SUNAT_PRODUCTION_ENABLE` | Global |
| `GET /api/v1/fiscal-series` | `INVOICE_READ`, `INVOICE_CREATE`, `ROLE_ADMIN` | `FISCAL_SERIES_MANAGE` | Global |
| `POST/PATCH /api/v1/fiscal-series/**` | `ROLE_ADMIN` | `FISCAL_SERIES_MANAGE` | Global |
| `POST /api/v1/invoices/emit`, `reconcile`, `retry` | `INVOICE_CREATE`, `ROLE_ADMIN` | — (o `X-Service-Token` MS-03) | Validada por `branchId` |
| `GET /api/v1/invoices/**` (lista, detalle, status, xml, cdr, pdf, ticket) | `INVOICE_READ`, `INVOICE_CREATE`, `ROLE_ADMIN` | — | Filtrada/Validada por `branchId` |
| `POST /api/v1/invoices/{id}/void`, `GET/POST /api/v1/voids/**` | `ROLE_ADMIN` | `INVOICE_VOID` | Validada por `branchId` |
| `POST /api/v1/summaries/daily`, `GET/POST /api/v1/summaries/**` | `ROLE_ADMIN` | `FISCAL_SUMMARY_MANAGE` | Global |

---

## 2. Lista Precisa de Cambios Pendientes en Otros Proyectos

> Por requerimiento estricto, **no se modificaron** los proyectos existentes; a continuación se detallan los cambios exactos por repositorio.

### A. MS-01 Auth (`C:\Users\Bryan\Downloads\kiments-auth-service`)
1. **Migración Flyway nueva (`V8__billing_granular_permissions.sql`)**:
   - Insertar en `auth.permissions`: `COMPANY_MANAGE`, `SUNAT_CONFIG_MANAGE`, `SUNAT_PRODUCTION_ENABLE`, `FISCAL_SERIES_MANAGE`, `INVOICE_VOID`, `FISCAL_SUMMARY_MANAGE` y asignarlos a `ADMIN` (y opcionalmente `INVOICE_VOID` / `FISCAL_SUMMARY_MANAGE` a un rol supervisor si aplica).
2. **`GET /api/v1/branches/directory`** (ya solicitado también por MS-03):
   - Exponer listado ligero de sucursales activas (`id`, `code`, `name`, `city`, `branchType`, `sunatCode`, `enabled`) con `@PreAuthorize("isAuthenticated()")` para que el POS no dependa de `ROLE_ADMIN`.

### B. MS-03 Ventas y Clientes (`C:\Users\Bryan\Downloads\kiments-sales-customers-service`)
1. **Actualizar `BillingClientPort` y reemplazar stub `BillingClientAdapter`**:
   - Extender `BillingEmissionRequest` con `branchId`, `originSaleDocumentNumber`, `pricesIncludeIgv`, `paymentCondition`, `installments`, `items` y `expectedTotal`.
   - Implementar llamada real `RestClient` hacia `POST ${app.billing.base-uri}/api/v1/invoices/emit` propagando `Idempotency-Key` y token (`Authorization` o `X-Service-Token`).
2. **Actualizar `SaleConfirmationTxService`**:
   - Permitir confirmar la venta comercial e inventario aunque MS-04 devuelva `202` o error transitorio de red, dejando `fiscalStatus = PENDING_BILLING` sin revertir venta ni stock.
3. **Agregar `POST /api/v1/sales/{id}/convert-fiscal`** en `SaleController`:
   - Permitir convertir una `NOTA_DE_VENTA` `CONFIRMED` en `BOLETA`/`FACTURA` llamando a MS-04 con el `saleId` original sin duplicar venta, cobro ni descuento de stock.
4. **Agregar `POST /api/v1/internal/sales/{saleId}/fiscal-status`**:
   - Endpoint autenticado con `X-Service-Token` e `Idempotency-Key` para recibir callbacks de `OutboxWorker` de MS-04 (`MS03_CALLBACK_ENABLED=true`).

### C. Frontend (`C:\Users\Bryan\Downloads\kiments-frontend`)
1. **Crear rutas proxy Next.js BFF (`/api/billing/[...path]/route.ts`)**:
   - Reenviar cookie de sesión como `Authorization: Bearer <access_token>` hacia `http://localhost:8084/api/v1/...` (análogo a `/api/sales/[...path]`).
2. **Migrar `src/features/company/` (`store.ts` y `company.tsx`)**:
   - Reemplazar `sessionStorage` por llamadas reales a `GET/POST/PATCH /api/v1/company`, `POST /api/v1/company/logo`, `GET/PUT /api/v1/sunat/config`, `POST /api/v1/sunat/certificate`, `POST /api/v1/sunat/config/test`.
   - Mapear explícitamente `businessName` como Razón Social oficial SUNAT y mostrar advertencia en UI de que `tokenUrl`/`cpeUrl`/`clientId`/`clientSecret` no aplican a SOAP SEE del Contribuyente.
   - Cambiar selector de `mode` de `"REAL (pendiente de backend)"` a `"REAL"`.
3. **Migrar `src/features/billing/series.tsx` y `series-store.ts`**:
   - Mantener `NOTA` y `COTIZACION` apuntando a MS-03 (`/api/v1/numbering/series`) y enrutar `FACTURA`, `BOLETA`, `NC_FACTURA`, `NC_BOLETA` hacia MS-04 (`/api/v1/fiscal-series`).
   - Ajustar validación de código de serie fiscal en UI a 4 caracteres (`^F[A-Z0-9]{3}$` / `^B[A-Z0-9]{3}$`) y añadir selector de `environment` (`BETA`/`PRODUCCION`) y `isDefault`.
4. **Actualizar `src/features/branches/`**:
   - Consumir `GET/PUT /api/v1/branches/{branchId}/fiscal-settings` para configurar la habilitación fiscal y código de establecimiento SUNAT por sucursal.
5. **Actualizar `src/features/sales/pos.tsx` y `src/features/sales-history/history.tsx`**:
   - Habilitar selección de `BOLETA` y `FACTURA` en POS cuando MS-03 + MS-04 estén activos.
   - Conectar "Convertir a factura/boleta" en `history.tsx` al endpoint de conversión de MS-03 (`POST /api/v1/sales/{id}/convert-fiscal`), mostrar estado SUNAT real (`PENDING`, `ACCEPTED`, `ACCEPTED_WITH_OBSERVATIONS`, `REJECTED`, `UNKNOWN`), botón de conciliación/reintento y descargas reales de PDF/Ticket/XML/CDR desde MS-04.
