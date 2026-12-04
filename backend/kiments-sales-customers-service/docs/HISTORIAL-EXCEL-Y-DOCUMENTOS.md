# Filtros del historial y documentos impresos

GET /api/v1/reports/sales/excel conserva branchId/from/to (LocalDate) y admite query, customerId, sellerId, documentType (NOTA_DE_VENTA/BOLETA/FACTURA), status (DRAFT/CONFIRMING/CONFIRMED/CANCELLED), orderNumber y orderSequence. Usa la misma Specification del historial, aplicada antes de generar ambas hojas. Parámetros omitidos mantienen compatibilidad; fechas por defecto Hoy en Lima. REPORT_READ y alcance de sucursal siguen siendo obligatorios. Exporta todos los registros coincidentes, no solo la página visible.

El frontend comparte los filtros entre tabla y exportación. En el historial, notas con fiscalStatus EMITTED y ventas FACTURA/BOLETA buscan su invoice en /sales/{id}/fiscal-status y descargan el PDF o ticket real de Facturación. Si el documento fiscal aún no está disponible, se informa sin sustituirlo por una nota interna. Requiere los permisos de lectura fiscal vigentes. Las cotizaciones conservan su ruta.

Tickets abiertos mediante popup de navegador, solicitado de forma sincrónica antes de cargar el blob. Se admite impresión y descarga con el visor nativo; si el navegador bloquea ventanas, se explica el bloqueo. El navegador controla la presentación final de su ventana.

Plantillas A4 y 80mm: logo actual, datos comerciales disponibles, líneas claras y totales. Notas internas no inventan IGV, QR ni aceptación SUNAT. Facturas/boletas conservan identidad y valores fiscales capturados al emitir, QR/hash reales y aviso BETA/SIMULADO. El estado se traduce sin confundir aceptación de emisión con baja. Contacto y logo actuales son de presentación; XML/CDR no se modifican.

Branding agrega address/phone/email a la respuesta pública autenticada existente (sin secretos). MS-03 consulta esa identidad antes de su transacción de lectura. La sobrecarga antigua de exportSalesExcel(branchId,from,to) se conserva.

Actualizar frontend y reiniciar Ventas/Clientes 8083 y Facturación 8084. Sin migraciones ni operaciones sobre datos reales. Volver a descargar/imprimir documentos para ver el nuevo diseño.
