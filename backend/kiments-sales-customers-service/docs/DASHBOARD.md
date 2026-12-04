# Dashboard comercial

GET /api/v1/reports/sales/dashboard?from=YYYY-MM-DD&to=YYYY-MM-DD&branchId=UUID

Requiere REPORT_READ. Por defecto Hoy, America/Lima. Máximo 366 días, sin fechas futuras. Scope de sucursal autorizado en servidor; un usuario sin sucursal no puede consultar todas.

Respuesta: totals (sales, month, previousMonth, count, cancelledCount, cancelledAmount, products, variants), sales (date, amount), payments/documents/statuses (label, value), products (id de variante, name, variant, quantity, amount).

Ventas y unidades: solo CONFIRMED, cancelaciones separadas; DRAFT y CONFIRMING excluidos. Mes actual y anterior son meses calendario respecto de hoy. Tendencia horaria si es un día; diaria en rangos, con ceros para intervalos vacíos. Consulta [inicio local, día siguiente al fin), sin duplicar medianoche. Pagos por operation_date o fecha local de registro, usando amount_applied (sin vuelto), solo de ventas confirmadas. Top 5 variantes ordenadas por cantidad y UUID para desempate. Las consultas agregan en SQL dentro de una lectura consistente, sin cargar todo el historial al navegador.

Stock: GET Catálogo /api/v1/stock/critical?branchId=UUID, STOCK_READ; existencias actuales, independientes del período. Hasta 10 filas agotadas (0) y 10 próximas a agotarse (1–3), únicamente producto y variante activos. Cada fila conserva sucursal, SKU y variante. Si Inventario falla o no hay permiso, el dashboard lo indica sin inventar existencias.

Despliegue: reiniciar Ventas/Clientes 8083 y Catálogo/Inventario 8082; actualizar frontend. No requiere migraciones ni cambios en Auth o Facturación. Los documentos del dashboard corresponden al estado comercial; la aceptación fiscal se consulta en Comprobantes.
