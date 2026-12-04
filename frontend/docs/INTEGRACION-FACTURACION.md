# Integración fiscal BETA — 02/12/2026

Implementado: Empresa/SUNAT/certificado/logo/series, sucursales fiscales,
emisión desde POS después de confirmar stock/pagos, conversión de notas,
consulta/polling, callbacks y listado /comprobantes con documentos.

## Activación local
1. Mantener SUNAT_PRODUCTION_DEPLOYMENT_ALLOWED=false.
2. Configurar en ambas terminales backend el MISMO INTERNAL_SERVICE_TOKEN
   aleatorio de al menos 32 bytes, sin publicarlo ni ponerlo en el navegador.
3. Ventas: BILLING_ENABLED=true, BILLING_BASE_URI=http://localhost:8084.
4. Facturación: MS03_CALLBACK_ENABLED=true, MS03_BASE_URI=http://localhost:8083.
5. Conservar las variables DB y BILLING_CRYPTO_MASTER_KEY indicadas en el
   README de cada servicio. No generar otra clave criptográfica para una BD
   que ya contiene secretos cifrados.
6. Reiniciar ambos backends. Frontend usa BILLING_API_URL=http://localhost:8084
   y SALES_API_URL=http://localhost:8083 por defecto.
7. Volver a iniciar sesión para cargar permisos nuevos de Auth.
8. Empresa: guardar datos fiscales válidos, activar FE; SUNAT: BETA + REAL
   para pruebas SOAP o SIMULADO para ensayo sin envío; guardar credenciales
   de pruebas y cargar certificado de pruebas. No usar datos reales en BETA.
9. Series: crear B001 y F001 BETA predeterminadas. Sucursales: guardar código
   SUNAT para habilitar su asignación fiscal, después de configurar Empresa.

POS muestra BOLETA/FACTURA cuando existen series BETA activas. La emisión
fiscal no repite pago ni stock. Un fallo fiscal conserva la venta confirmada
y pendiente. Si MS-04 no respondió, el worker de Ventas reintenta con clave
estable y snapshots comerciales, sin guardar JWT de usuario. El mismo token
interno es necesario para ese worker y los callbacks.

Los callbacks vuelven a consultar MS-04 como fuente de verdad; no confían en
el estado enviado en el body. Se conserva la nota original al convertirla.
Una venta con emisión fiscal vinculada/pendiente bloquea anulación comercial
simple: requiere el procedimiento fiscal correspondiente.

Comprobantes y series en la UI están acotados a BETA en esta entrega.
No habilitar producción sin revisar su selección de ambiente y requisitos.

Verificación: pruebas aisladas Java y TypeScript. No se enviaron comprobantes
SUNAT ni se crearon ventas reales. Queda pendiente la prueba de usuario con
los servicios reiniciados/configurados; no se afirma validación end-to-end
real en esta sesión.


Cierre: callbacks persistentes y receptor técnico conectado; POS habilita las
series BETA predeterminadas y emite después de confirmación comercial.
Listado Comprobantes activo en navegación. Se conserva serie solicitada en
el borrador para no cambiar el payload de idempotencia durante recuperación.
Pruebas Java de Ventas incluyen HTTP local ficticio, snapshots de cliente,
clave estable, asignación de número y distinción de modo SIMULADO, además de
filtro de callbacks. No se usaron registros comerciales reales.


### Comprobantes: filtros y Excel (2026-12-03)
El listado usa `/api/billing/invoices/register` y el reporte `/api/billing/invoices/excel`.
Ambos reciben las mismas fechas y filtros de cliente, vendedor, sucursal, tipo y grupo de estado.
El vendedor se obtiene de la venta vinculada, nunca del usuario técnico que procesó la emisión.
Los pickers de cliente/usuario reutilizan los de Historial; el directorio de usuarios requiere ADMIN + USER_READ.
MS-04 documenta los grupos y límites en `docs/CONTRATO-API-FRONTEND.md`.
El botón Acciones captura el elemento del botón antes de actualizar estado para evitar perder `event.currentTarget`.
Los cambios de presentación están limitados al módulo Comprobantes y su CSS `iv-*`.


### Acciones fiscales del listado
El menú muestra Ver detalle, Generar nota de crédito, Dar de Baja SUNAT, documentos PDF/ticket y sección SUNAT (XML/CDR).
La nota de crédito informa que todavía no está disponible; MS-04 responde 501 para su emisión y no se simula funcionalidad.
La baja usa exclusivamente POST invoices/{UUID}/void con motivo obligatorio (máximo 200 caracteres), confirmación explícita y permiso ADMIN/INVOICE_VOID.
Solo habilita el formulario para FACTURA aceptada, no simulada. En boletas, simulados o estados no elegibles explica el motivo; el servidor vuelve a validar sucursal, plazos y estado.
No hay reintentos automáticos de esta escritura. Después de error se pide consultar el estado antes de repetir.
CDR y XML se muestran deshabilitados cuando hasCdr/hasXml es falso; nunca se fabrica un CDR para simulados.


### Configuración SUNAT: formularios y guardado
Los campos opcionales nulos del API se normalizan con valores vacíos antes de renderizar inputs controlados.
El guardado y la prueba se bloquean mutuamente y muestran progreso; no se reintentan escrituras automáticamente.
Los 409 de concurrencia recargan la versión y conservan los campos pendientes para que el administrador revise antes de reintentar.
Un certificado seleccionado requiere su contraseña y no se considera subido hasta guardar correctamente.
Probar conexión utiliza la configuración ya guardada y solicita checkRemoteConnectivity=true; no emite comprobantes.
Los errores y resultados se presentan junto a los botones para que sean visibles al desplazarse al final del formulario.


### Baja de boletas y cancelación con stock
Comprobantes distingue la baja exclusivamente fiscal de la cancelación comercial con devolución física confirmada.
Boletas y facturas aceptadas pueden solicitar su baja según el flujo fiscal aplicable. La petición añade `notDelivered`.
La cancelación con stock usa las rutas MS-03 `sales/{id}/cancellation` y `sales/{id}/cancellation/continue`;
requiere SALE_CANCEL o ADMIN y la autorización fiscal correspondiente si debe solicitar una baja nueva.
El estado se conserva en el servidor: reabrir el mismo comprobante recupera una cancelación pendiente.
Consultar `docs/BAJAS-Y-CANCELACION-DE-VENTAS.md` en ambos backends para el contrato y las migraciones.
Sustituye la restricción anterior que impedía bajas de boletas. Notas de crédito siguen sin implementación.


### Respuesta de la baja y CDR separado
Comprobantes incorpora “Respuesta y CDR de baja” en Acciones y una sección equivalente en el detalle.
Muestra estado de la operación, código RC/RA, ticket, código y mensaje devueltos por Facturación.
El CDR de emisión conserva su descarga separada. La descarga de baja usa `/api/billing/invoices/{id}/void-cdr`
y aparece únicamente si el backend declara `hasCdr=true` y la operación no es simulada.
Las consultas pendientes se actualizan cada cinco segundos durante dos minutos, sin enviar comprobantes ni reenviar bajas.
