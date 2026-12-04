# Alcance personal del vendedor

Los usuarios no administradores consultan sus propias ventas dentro de la sucursal asignada. El servidor resuelve el vendedor desde la sesión; rechaza intentar seleccionar otro vendedor en Ventas. Historial, Excel, detalle, pagos, PDF comercial, confirmaciones repetidas y conversión fiscal comparten ese control.

Comprobantes resuelve las ventas propias con el token del solicitante antes de paginar o exportar. Los enlaces de detalle, estado, PDF, ticket, XML, CDR y baja verifican la venta de origen antes de ejecutar la operación. Una caída de Ventas no habilita el acceso global. Los procesos internos autenticados conservan sus permisos de servicio.

Dashboard y Excel personal admiten SALE_READ/SALE_CREATE sin conceder REPORT_READ. Todas las consultas del dashboard incorporan el vendedor, incluidos pagos, meses y productos. El vendedor puro no muestra inventario ni navegación de Catálogo/Stock; el rol VENTAS_ALMACEN conserva esas herramientas según sus permisos. PRODUCT_READ sigue disponible para vender desde POS.

La conversión detecta comprobantes ya asociados y conserva la clave convert-{saleId}. Los errores conocidos de configuración, series, documentos e idempotencia muestran una explicación concreta. No se emite un segundo comprobante para resolver un conflicto de idempotencia.

Después de actualizar: reiniciar Ventas/Clientes (8083), Facturación (8084) y recargar el frontend. No requiere migración ni cambios en datos existentes.
