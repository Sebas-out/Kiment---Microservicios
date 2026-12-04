# KIMENTS POS — Matriz de Endpoints y Permisos
## MS-03 Ventas y Clientes Service

---

## 1. Permisos Existentes Utilizados de Auth Service

Los siguientes permisos provienen del modelo RBAC actual de `kiments-auth-service` y son evaluados por las anotaciones `@PreAuthorize`:

| Permiso RBAC | Descripción de Alcance en MS-03 |
|---|---|
| `CUSTOMER_READ` | Consultar catálogo de clientes, detalle, resumen de compras e historial. |
| `CUSTOMER_WRITE` | Registrar clientes formales, clientes rápidos por celular, editar datos o desactivar. |
| `SALE_CREATE` | Previsualizar cálculos de venta, crear borrador persistente y confirmar venta en caja POS. |
| `SALE_READ` | Consultar historial de ventas y detalle de operaciones. |
| `QUOTATION_CREATE` | Crear cotizaciones comerciales y convertirlas a venta definitiva. |
| `QUOTATION_READ` | Consultar historial y detalle de cotizaciones. |
| `REPORT_READ` | Acceder a los reportes comerciales de ventas (KPIs, gráficos y exportación a Excel). |
| `ROLE_ADMIN` | Configuración administrativa de series, métodos de pago, anulación y corrección de pagos. |

---

## 2. Permisos Nuevos Propuestos para Auth Service

Para una granularidad de seguridad óptima en producción comercial, se propone incorporar en `kiments-auth-service` los siguientes permisos complementarios (mientras tanto, estas acciones quedan resguardadas por `ROLE_ADMIN`):

| Permiso Propuesto | Rol Asignable | Acción Protegida |
|---|---|---|
| `SALE_CANCEL` | `ADMIN`, `SUPERVISOR_CAJA` | Anulación de ventas confirmadas y devolución de mercadería. |
| `PAYMENT_CORRECT` | `ADMIN`, `SUPERVISOR_CAJA` | Corrección auditada de método o monto de un pago registrado. |
| `SERIES_MANAGE` | `ADMIN` | Creación y ajuste administrativo de correlativos de series. |
| `PAYMENT_METHOD_MANAGE` | `ADMIN` | Creación de métodos de pago y configuración de cuentas bancarias. |

---

## 3. Matriz Completa de Endpoints y Seguridad

| Método | Endpoint | Autorización Requerida | Alcance de Sucursal | Descripción |
|---|---|---|---|---|
| **CLIENTES** | | | | |
| `GET` | `/api/v1/customers` | `hasAuthority('CUSTOMER_READ')` | Global | Listado paginado con filtros de texto y tipo de documento. |
| `POST` | `/api/v1/customers` | `hasAuthority('CUSTOMER_WRITE')` | Global | Registro formal con validación estricta de DNI/RUC/CE. |
| `POST` | `/api/v1/customers/quick` | `hasAuthority('CUSTOMER_WRITE')` | Global | Registro rápido de cliente por celular en caja. |
| `GET` | `/api/v1/customers/generic` | `isAuthenticated()` | Global | Obtener el cliente genérico inmutable del sistema. |
| `GET` | `/api/v1/customers/{id}` | `hasAuthority('CUSTOMER_READ')` | Global | Obtener detalle de cliente por UUID. |
| `PATCH` | `/api/v1/customers/{id}` | `hasAuthority('CUSTOMER_WRITE')` | Global | Actualización de datos (prohíbe cliente genérico). |
| `PATCH` | `/api/v1/customers/{id}/status` | `hasAuthority('CUSTOMER_WRITE')` | Global | Activar o desactivar cliente (prohíbe genérico). |
| `DELETE` | `/api/v1/customers/{id}` | `hasAuthority('CUSTOMER_WRITE')` | Global | Eliminación lógica conservando referencias. |
| `GET` | `/api/v1/customers/{id}/purchase-summary` | `hasAuthority('CUSTOMER_READ')` | Global | KPIs de compras acumuladas, ticket promedio y última fecha. |
| `GET` | `/api/v1/customers/{id}/sales` | `hasAuthority('CUSTOMER_READ')` | Global | Listado paginado de ventas confirmadas del cliente. |
| **MÉTODOS DE PAGO** | | | | |
| `GET` | `/api/v1/payment-methods` | `isAuthenticated()` | Global | Listar métodos de pago (Efectivo, Yape, Plin, Transferencia, etc.). |
| `POST` | `/api/v1/payment-methods` | `hasRole('ADMIN')` | Global | Crear nuevo método con código estable. |
| `GET` | `/api/v1/payment-methods/{id}` | `isAuthenticated()` | Global | Detalle del método con sus cuentas. |
| `PATCH` | `/api/v1/payment-methods/{id}` | `hasRole('ADMIN')` | Global | Modificar nombre o categoría del método. |
| `PATCH` | `/api/v1/payment-methods/{id}/status` | `hasRole('ADMIN')` | Global | Habilitar o inhabilitar método. |
| `DELETE` | `/api/v1/payment-methods/{id}` | `hasRole('ADMIN')` | Global | Desactivación por eliminación lógica. |
| `GET` | `/api/v1/payment-methods/{id}/accounts` | `isAuthenticated()` | Global | Listar cuentas o números CCI del método. |
| `POST` | `/api/v1/payment-methods/{id}/accounts` | `hasRole('ADMIN')` | Global | Agregar cuenta bancaria o número de referencia. |
| `PATCH` | `/api/v1/payment-methods/{id}/accounts/{accountId}` | `hasRole('ADMIN')` | Global | Editar cuenta bancaria. |
| `DELETE` | `/api/v1/payment-methods/{id}/accounts/{accountId}` | `hasRole('ADMIN')` | Global | Eliminar cuenta bancaria. |
| `GET` | `/api/v1/branches/{branchId}/payment-method-settings` | `hasRole('ADMIN') or hasAuthority('PAYMENT_READ')` | Validada | Requisitos de comprobante de pago por sucursal. |
| `PUT` | `/api/v1/branches/{branchId}/payment-method-settings` | `hasRole('ADMIN')` | Validada | Guardar requisitos y métodos activos por sucursal. |
| `GET` | `/api/v1/pos/payment-options` | `isAuthenticated()` | Resuelta | Opciones y requisitos de pago listos para POS de sucursal. |
| **SERIES Y NUMERACIÓN** | | | | |
| `GET` | `/api/v1/numbering/series` | `isAuthenticated()` | Global | Listar series comerciales, correlativos y campos editables. |
| `POST` | `/api/v1/numbering/series` | `hasRole('ADMIN')` | Global | Crear serie de NOTA_DE_VENTA o COTIZACION. |
| `GET` | `/api/v1/numbering/series/{id}` | `isAuthenticated()` | Global | Detalle de serie por ID. |
| `PATCH` | `/api/v1/numbering/series/{id}` | `hasRole('ADMIN')` | Global | Actualizar serie (prohíbe cambiar código si ya fue usada). |
| `PATCH` | `/api/v1/numbering/series/{id}/status` | `hasRole('ADMIN')` | Global | Habilitar o deshabilitar serie. |
| **VENTAS POS** | | | | |
| `POST` | `/api/v1/sales/preview` | `hasAuthority('SALE_CREATE')` | Resuelta | Previsualizar cálculo de totales y descuentos sin persistir. |
| `POST` | `/api/v1/sales` | `hasAuthority('SALE_CREATE')` | Resuelta | Crear borrador persistente de venta (DRAFT). |
| `POST` | `/api/v1/sales/{id}/confirm` | `hasAuthority('SALE_CREATE')` | Validada | Confirmación idempotente con descuento de inventario. |
| `GET` | `/api/v1/sales` | `hasAuthority('SALE_READ') or hasAuthority('SALE_CREATE')` | Filtrada | Historial con filtros dinámicos (query, fechas, sucursal). |
| `GET` | `/api/v1/sales/{id}` | `hasAuthority('SALE_READ') or hasAuthority('SALE_CREATE')` | Validada | Detalle de venta con items, pagos y snapshots. |
| `GET` | `/api/v1/sales/{id}/operation-status` | `hasAuthority('SALE_READ') or hasAuthority('SALE_CREATE')` | Validada | Estado de sincronización distribuida con Inventario/SUNAT. |
| `POST` | `/api/v1/sales/{id}/cancel` | `hasAuthority('SALE_CANCEL') or hasRole('ADMIN')` | Validada | Anulación y devolución física de mercadería. |
| `GET` | `/api/v1/sales/{id}/payments` | `hasAuthority('SALE_READ') or hasAuthority('PAYMENT_READ')` | Validada | Pagos registrados en la venta. |
| `POST` | `/api/v1/sales/{id}/payments/{paymentId}/corrections` | `hasAuthority('PAYMENT_CORRECT') or hasRole('ADMIN')` | Validada | Corrección auditada de método o monto de pago. |
| **COTIZACIONES** | | | | |
| `GET` | `/api/v1/quotations` | `hasAuthority('QUOTATION_READ') or hasAuthority('QUOTATION_CREATE')` | Filtrada | Historial paginado de cotizaciones. |
| `POST` | `/api/v1/quotations` | `hasAuthority('QUOTATION_CREATE')` | Resuelta | Crear cotización formal con número correlativo. |
| `GET` | `/api/v1/quotations/{id}` | `hasAuthority('QUOTATION_READ') or hasAuthority('QUOTATION_CREATE')` | Validada | Detalle de cotización. |
| `PATCH` | `/api/v1/quotations/{id}` | `hasAuthority('QUOTATION_CREATE')` | Validada | Actualizar observaciones en cotizaciones activas. |
| `POST` | `/api/v1/quotations/{id}/convert-to-sale` | `hasAuthority('SALE_CREATE') and hasAuthority('QUOTATION_CREATE')` | Validada | Conversión atómica a venta definitiva preservando precios. |
| **DOCUMENTOS PDF** | | | | |
| `GET` | `/api/v1/sales/{id}/documents/pdf` | `hasAuthority('SALE_READ') or hasAuthority('SALE_CREATE')` | Validada | PDF de nota de venta interna (`format=TICKET_80` o `A4`). |
| `GET` | `/api/v1/quotations/{id}/documents/pdf` | `hasAuthority('QUOTATION_READ') or hasAuthority('QUOTATION_CREATE')` | Validada | PDF de cotización comercial en formato A4. |
| **REPORTES COMERCIALES** | | | | |
| `GET` | `/api/v1/reports/sales/summary` | `hasAuthority('REPORT_READ')` | Filtrada | KPIs del día, del mes y del periodo en Lima. |
| `GET` | `/api/v1/reports/sales/daily` | `hasAuthority('REPORT_READ')` | Filtrada | Tendencia diaria para gráfico de línea. |
| `GET` | `/api/v1/reports/sales/by-document-type` | `hasAuthority('REPORT_READ')` | Filtrada | Desglose por tipo de comprobante para gráfico de barras. |
| `GET` | `/api/v1/reports/sales/by-status` | `hasAuthority('REPORT_READ')` | Filtrada | Emitidas vs Anuladas para gráfico circular. |
| `GET` | `/api/v1/reports/sales/by-branch` | `hasAuthority('REPORT_READ')` | Filtrada | Concentración de ventas por establecimiento. |
| `GET` | `/api/v1/reports/sales/excel` | `hasAuthority('REPORT_READ')` | Filtrada | Exportación en formato Excel (.xlsx) con 2 hojas completas. |
