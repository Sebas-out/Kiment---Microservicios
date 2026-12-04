# Integración de Ventas y Clientes (MS-03)

El frontend normal usa el servicio real por medio de `/api/sales/*`. La URL privada se configura con `SALES_API_URL` (por defecto `http://localhost:8083`). El navegador no recibe el token JWT: el BFF reutiliza la sesión HttpOnly y verifica permisos antes de llamar al servicio.

## Ejecución

Iniciar Auth (8080), Catálogo/Inventario (8082) y Sales/Customers (8083). Desde `kiments-frontend`, ejecutar `npm run dev` y abrir la URL que indique Next.js. La sesión necesita los permisos de cada módulo; renovar el inicio de sesión si se añadieron permisos en Auth.

`npm run demo` mantiene la simulación explícita. No usar ese comando para comprobar la integración real. No se sustituyen errores del servicio por datos de demostración en el modo normal.

## Pantallas conectadas

- Clientes: búsqueda y paginación, crear, crear rápido, editar, activar/desactivar, eliminación lógica, resumen e historial de compras. Cliente genérico obtenido del servicio.
- Métodos de pago: CRUD, cuentas estructuradas y reglas por sucursal; POS respeta requisitos de código, fecha y hora.
- Series comerciales: listar, crear, editar campos permitidos y activar/desactivar. MS-03 gestiona NOTA_DE_VENTA y COTIZACION. El tipo es inmutable y la serie usada respeta editableFields.
- POS: catálogo real, selección de sucursal/cliente, vista previa calculada por el servidor, borrador y confirmación separados, consulta de estado, PDF A4/ticket desde el backend.
- Cotizaciones: cliente identificado obligatorio, creación, historial, detalle, edición de observaciones, conversión a venta y PDF.
- Historial de ventas: búsqueda, fechas, estado y sucursal con paginación del servidor; detalle, pagos, corrección auditada del primer pago, anulación, consulta de operación y recuperación de confirmación.
- Reportes: resumen, tendencia, distribución por tipo/estado/sucursal y Excel generado por el backend.

## Diferencias del contrato documental y el código

Se contrastó CONTRATO-FRONTEND-MS03.md con controladores, DTOs y enums. La implementación usa los campos reales: descuentos NONE/PERCENT/FIXED; estado comercial CANCELLED; opciones POS id/enabled; resumen de cliente totalPurchasesCount/totalSpent; reportes todayAmount/monthAmount/periodAmount/averageTicket/emittedVouchersCount/cancelledVouchersCount. Los importes del API están expresados en soles; se convierten a centavos para el modelo visual existente.

PATCH de cotizaciones solo admite observations. No se envían cambios de productos, cliente, sucursal ni descuentos a ese endpoint. No existe endpoint de consulta externa de DNI/RUC en este servicio.

## Dependencias pendientes en los backends

1. El adaptador de inventario de MS-03 solicita POST /api/v1/stock/sales/deduct y su operación de devolución. El StockController revisado en Catálogo solo expone ajuste manual y consultas. Mientras falte ese contrato, la confirmación/anulación que afecta stock puede responder INVENTORY_CONTRACT_UNAVAILABLE. No se reemplaza por ajustes manuales desde el frontend.
2. La conversión de cotización crea un borrador antes de confirmar y registra la idempotencia al final. Una falla intermedia puede dejar un borrador sin marcar la cotización como convertida. La pantalla bloquea la repetición tras errores 5xx durante la sesión y dirige al historial; el backend debe garantizar recuperación persistente de la conversión y su vínculo con la venta. Recargar la página no soluciona este problema del backend.
3. BOLETA/FACTURA dependen del servicio de Facturación pendiente; el modo real ofrece NOTA_DE_VENTA. Empresa/SUNAT no se conectan a MS-03 porque este no provee sus endpoints.

Las creaciones sin respuesta pueden haber sido procesadas. Se muestra el resultado incierto y se pide revisar el historial antes de repetir; no hay reintentos automáticos de escrituras. La confirmación reutiliza el mismo borrador y clave en la sesión de la pantalla.

## Verificación realizada

Comprobación estática `npm run typecheck`. No se hicieron ventas, cobros ni cambios de stock de prueba. El usuario realizará la prueba manual con sus servicios activos. El código de los backends no se modificó.


## Ajustes de experiencia y presentación (diciembre 2026)

- Venta confirmada y cotización creada limpian el pedido automáticamente. La notificación dura 8,5 segundos y permite abrir PDF/detalle. Un borrador pendiente o una operación incierta conserva sus datos; no se muestra éxito ni se limpia.
- Historial comercial: filtros reales de documento, cliente, usuario (con permiso de Auth), sucursal, periodo/rango y número de pedido; menú flotante con documentos; detalle con resumen, identidad y pagos. Las operaciones fiscales futuras no se simulan.
- Clientes: Más recientes / Nombre A–Z / Nombre Z–A, con comparación española natural. Como MS-03 ignora ordenación dinámica, el BFF reúne páginas autorizadas de 100 registros, ordena el conjunto filtrado y después pagina. No se limita a ordenar la página visible. Máximo operativo 20 000 coincidencias y 30 segundos; ante exceso o cambios durante la consulta solicita acotar/actualizar en vez de devolver orden parcial. Para mayor escala se debe añadir ordenación nativa al backend.
- Nombres: el BFF reemplaza solamente etiquetas vacías o que contienen UUID por nombres reales de Auth. Usa el perfil actual para el propio usuario y consulta otros usuarios/sucursales solo con rol y permisos de directorio. No cambia snapshots válidos, tablas ni datos históricos. Si no puede resolver un nombre conserva el dato original; completar los snapshots en origen sigue siendo la solución definitiva para todos los roles.
- No se realizaron confirmaciones, anulaciones, pagos ni movimientos reales para verificar estos cambios. Verificación estática: npm run typecheck.


## Preparación de conversión fiscal

`FiscalConversion` conserva la nota de venta, permite elegir BOLETA/FACTURA y cliente, y editar el cliente mediante MS-03 si tiene permiso. Recibe un adaptador opcional `onConvert` y series fiscales verificadas; no inventa rutas de Billing ni series B101/F101. Sin adaptador, muestra la dependencia y deshabilita la emisión. Cuando Facturación esté listo, conectar un BFF con autorización INVOICE_CREATE, idempotencia persistente y vínculo entre nota e invoice; consultar el estado antes de reintentar una emisión incierta. La conversión no debe volver a descontar stock ni cobrar otra vez.

## Pedido corto pendiente en Sales

Sales actualmente genera `ORD-` + fecha + seis dígitos aleatorios (`SaleService.generateOrderNumber`). El frontend conserva ese identificador completo. Para mostrar `#16498`, Sales debe publicar un número de pedido corto único generado con secuencia de PostgreSQL y restricción de unicidad, migración compatible con registros existentes, búsqueda y DTOs coherentes. No derivar el número del UUID, índice de página, correlativo fiscal ni recortar los dígitos aleatorios. Mantener el UUID como identificador técnico y preservar referencias históricas.


## Contrato MS-03 V2/V3 conectado

Esta actualización sustituye los pendientes anteriores de ordenación y pedido corto:

- El historial/detalle muestran `#orderSequence` cuando viene del servicio; UUID y orderNumber originales conservan su función y rutas. Buscar pedido acepta `42` o `#42` y envía `orderSequence=42`; referencias ORD antiguas siguen usando orderNumber.
- Clientes solicita sortBy=name/sortDir=asc|desc para A–Z/Z–A, sortBy=createdAt/sortDir=asc para Más antiguos. Sin parámetros se mantiene Más recientes. Se retiraron customer-order.ts y la agregación provisional del BFF: filtrado, orden y paginación ocurren en MS-03.
- QuickResponse conserva el DTO del cliente más created/reused/resolution. Al reutilizar, POS selecciona al existente y avisa que no se creó otro.
- El BFF preserva normalizedPhone/candidates/existingCustomer de los conflictos documentados. El formulario usa su Picker existente para elegir un candidato activo; recupera el cliente autorizado antes de seleccionarlo. No reactiva inactivos ni duplica clientes ante un conflicto.
- Los conflictos de documento/activación muestran el detalle del backend; las restricciones efectivas pertenecen a PostgreSQL/MS-03.
- Sin cambios de estilos ni componentes de presentación. No se ejecutaron operaciones reales ni cambios en los backends; comprobación estática con npm run typecheck.


## Edición completa de cotizaciones conectada

El contrato ampliado PATCH /quotations/{id} se usa desde el mismo POS para cargar y actualizar cotizaciones activas. La ruta /cotizaciones/{id}/editar conserva los estilos existentes. El menú del historial enlaza a esa ruta.

Se hidratan cliente, sucursal, ítems, cantidades, tipo de precio, precios guardados, descuento y observaciones. Se envía version y solo campos modificados; si solo cambian observaciones no se reenvían ítems para evitar recálculos de precios innecesarios. El servidor conserva número/serie y calcula los importes definitivos.

Ante QUOTATION_VERSION_CONFLICT, QUOTATION_CONVERSION_IN_PROGRESS o QUOTATION_NOT_EDITABLE se detiene el guardado y se permite descartar el borrador local y recargar expresamente. No se reintentan escrituras automáticamente. El guardado exitoso notifica con el importe del servidor y vuelve al historial. Sin cambios de CSS ni operaciones reales de prueba.
