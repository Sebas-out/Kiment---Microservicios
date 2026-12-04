# Reporte de productos

Ruta web: /reportes/productos, menú Reportes → Productos; requiere REPORT_READ. BFF GET /api/reports/products?from=YYYY-MM-DD&to=YYYY-MM-DD&branchId=UUID.

Ventas: GET MS-03 /api/v1/reports/sales/products con los mismos filtros. Hoy por defecto en America/Lima, rango inclusivo local y fin exclusivo del día siguiente; máximo 366 días, sin fechas futuras. El servidor aplica el alcance autorizado de sucursal. Solo CONFIRMED; no borradores ni anuladas. SUM de quantity y total neto de líneas, agrupado por UUID de variante y producto. Devuelve units, amount, topUnits y topAmount (8), byProduct (productId,amount), heatmap (color,size,units,amount). Una consulta agregada; no se descarga historial de ventas al navegador. Totales y mapa incluyen todas las variantes, aunque los rankings muestran ocho. El gráfico de montos agrupa el resto como Otras variantes para conservar total y porcentajes.

Catálogo: GET MS-02 /api/v1/reports/inventory/products?branchId=UUID devuelve products, variants, outOfStock. Productos activos globales y variantes activas de productos activos; stock agrupado por variante en sucursal autorizada o todas, sin duplicar por locales. Sin saldo se interpreta cero. Los conteos son actuales e independientes del período.

POST MS-02 /api/v1/reports/inventory/products/context recibe {productIds:[UUID],colors:[string]}, máximo 500 por lista, y devuelve categories [{productId,categoryId,category}] y colors [{name,hex}]. Operación de lectura con REPORT_READ o STOCK_REPORT_READ. El BFF divide listas grandes en lotes, usa JWT y endpoints fijos; no cruza esquemas de bases de datos. Las categorías corresponden al catálogo actual, no a una categoría fiscal histórica. Productos eliminados/sin metadata se conservan en Sin categoría disponible. Colores no resueltos usan el color del sistema.

Si Catálogo falla, se conservan las ventas y se informa la indisponibilidad, sin inventar cero en indicadores o categorías. Rotación promedio se define explícitamente como unidades vendidas / variantes activas; no es rotación contable basada en inventario medio. Cero variantes => indicador no calculable.

Despliegue: actualizar frontend y reiniciar Ventas/Clientes 8083 y Catálogo/Inventario 8082. No requiere migraciones ni cambios en Auth/Facturación. No se modifican registros de negocio. H2 añadido únicamente como dependencia de prueba en Catálogo para comprobar agregaciones de stock y metadata.
