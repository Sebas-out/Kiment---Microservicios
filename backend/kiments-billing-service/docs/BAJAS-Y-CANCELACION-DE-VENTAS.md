# Baja fiscal y cancelación con devolución de mercadería

## Operaciones separadas
- `POST /api/v1/invoices/{invoiceId}/void` en MS-04 recibe `{ "reason": "Motivo", "notDelivered": true }`.
  Solo solicita la baja fiscal: conserva la venta y el stock. Requiere ADMIN o INVOICE_VOID, alcance de sucursal,
  comprobante aceptado, ambiente/emisor coincidentes y plazo válido. Si el comprobante fue otorgado al cliente,
  corresponde evaluar una nota de crédito (su emisión continúa pendiente de implementación).
- Las facturas usan Comunicación de Baja RA. Las boletas usan Resumen Diario RC con ConditionCode=3.
  Se conserva el XML/CDR de emisión; la evidencia de baja queda en la operación fiscal correspondiente.
- Repetir una solicitud mientras está pendiente o ya dada de baja devuelve la misma operación fiscal.

## Cancelación comercial de una venta fiscal
Endpoints MS-03 (JWT del usuario; ADMIN o SALE_CANCEL para escrituras):
- `GET /api/v1/sales/{saleId}/cancellation`: consulta de la solicitud persistida; 404 si no existe.
- `POST /api/v1/sales/{saleId}/cancellation`:
  `{ "invoiceId": "UUID", "reason": "Motivo", "goodsReturned": true, "notDelivered": true }`.
- `POST /api/v1/sales/{saleId}/cancellation/continue`: continúa una solicitud existente, sin crear otra venta ni otro descuento.

La relación venta/comprobante se verifica con Facturación; se valida sucursal y confirmación de recepción física
antes de registrar el propósito de cancelación. Solo se permite una solicitud por venta. Se impide reemitir
comprobantes desde Ventas mientras existe una cancelación en curso.

Estados: WAITING_FISCAL, READY_TO_RETURN, COMPLETED, FISCAL_REJECTED, NEEDS_ATTENTION.
Nunca se devuelve stock con una baja pendiente, rechazada o incierta. Antes de devolver se comprueba que no exista
otro comprobante activo de reemplazo. El servidor toma variantes y cantidades completas de la venta, no del navegador.
La devolución usa la clave fija `fiscal-cancel-{saleId}` y el endpoint existente de Inventario; sus respuestas deben
confirmar explícitamente RETURNED para la misma venta. Un estado genérico RETURNED no basta como prueba de una
devolución completa, porque podría corresponder a una devolución parcial ajena a esta solicitud.

La venta solo termina CANCELLED / ANNULLED / RETURNED después de la confirmación de Inventario. No hay llamadas HTTP
dentro de estas transacciones locales. Una pérdida de respuesta conserva el propósito y permite repetir la misma
solicitud idempotente. Una concesión temporal de procesamiento evita dos continuaciones concurrentes.

No se genera un reembolso monetario automáticamente. La devolución de dinero se concilia por separado.

## Recuperación
MS-04 prepara y firma el archivo y registra el job de envío en la misma transacción. El worker envía SOAP fuera de
la transacción y consulta el ticket después. Si se pierde el ticket tras iniciar transmisión, no reenvía a ciegas:
conserva VOID_PENDING y solicita revisión. Los rechazos de baja conservan el estado de emisión aceptada.
Los resultados fiscales definitivos utilizan también el callback durable existente hacia MS-03.

El frontend consulta y continúa la cancelación cada cinco segundos mientras el cuadro está abierto (máximo cinco
minutos por ciclo). Si se cierra la página o vence la sesión, la solicitud queda persistida. Al reabrir las acciones
del mismo comprobante se recupera y puede continuarse con una sesión autorizada. No se almacenan JWT para trabajos
de devolución en segundo plano. Una baja rechazada o un resultado incierto requiere revisar la causa antes de continuar.

## Interfaz
En Comprobantes > Dar de Baja SUNAT:
1. Solo dar de baja el comprobante: no devuelve stock.
2. Cancelar venta y devolver mercadería: exige confirmación de recepción física; devuelve stock al completar el flujo.
Para una factura ya dada de baja, elegir la segunda opción permite completar la cancelación comercial pendiente.
Los cambios visuales se limitan a Comprobantes.

## Despliegue local
Detener y reiniciar MS-04 (8084) y MS-03 (8083), conservando las variables de entorno actuales. Los JAR ya se
empaquetaron con pruebas. Flyway aplica V3 en billing (contexto de baja) y V4 en sales (cancelaciones y estados).
No se necesita ejecutar SQL manual ni cambiar usuarios/claves. Inventario, Auth y sus credenciales no se modificaron.
Mantener el worker de Facturación activo para enviar las bajas y consultar tickets. Recargar el frontend.

## Verificación
Pruebas aisladas con H2/Mockito: boleta ConditionCode=3, aceptación/rechazo/resultado incierto, conservación de CDR,
idempotencia fiscal, límites por sucursal, stock diferido, recuperación de pérdida de respuesta y continuaciones concurrentes.
Migrations V1..V3 billing y V1..V4 sales aplicadas sobre PostgreSQL 17 aislado, sin acceder a la base real.
No se emitieron ni anularon comprobantes reales, ni se alteró inventario real durante estas verificaciones.

## Referencia oficial
SUNAT, Boleta de Venta Electrónica desde los Sistemas del Contribuyente:
https://cpe.sunat.gob.pe/tipos_de_comprobantes/boleta
La baja de boletas se informa en Resumen Diario; no se trata como RA de factura.
