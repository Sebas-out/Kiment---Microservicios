# Integración fiscal — 02/12/2026
POS confirma inventario y venta antes de solicitar emisión asíncrona a MS-04.
FiscalRecoveryWorker usa registros CONFIRMED/PENDING_BILLING como pendientes
durables, cada 60s, lote 10, con clave sale-{saleId} y snapshots de venta.
Conversión de nota usa convert-{saleId}; no toca inventario ni pagos.
POST /api/v1/internal/sales/{id}/fiscal-status solo acepta X-Service-Token
válido y autoridad técnica restringida al callback. Consulta MS-04 como fuente
de verdad; repetir callback no repite acciones comerciales.
INTERNAL_SERVICE_TOKEN debe coincidir en ambos backends. No exponer al BFF.
GET /api/v1/sales/{id}/fiscal-status sincroniza también desde el detalle.
Producción sigue deshabilitada; frontend fiscal de esta entrega usa BETA.
