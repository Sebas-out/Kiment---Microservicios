# Dashboard de Almacén

El rol ALMACEN ve un panel de inventario propio en /dashboard. No consulta endpoints de ventas ni necesita REPORT_READ.

GET /api/v1/stock/dashboard exige STOCK_READ y PRODUCT_READ. El backend resuelve la sucursal desde la sesión y rechaza sucursales ajenas o usuarios operativos sin asignación. Existencias, agotados y stock bajo se calculan únicamente dentro de ese alcance. Las variantes sin balance registrado cuentan como cero. Productos y variantes deshabilitados se excluyen.

El catálogo es compartido: productos registrados, fotos, categorías y novedades de los últimos siete días no representan autoría individual (el modelo no registra quién creó cada producto). El panel lo identifica como catálogo compartido y muestra la sucursal junto a las existencias.

Incluye ocho indicadores, distribución de stock, categorías, diez alertas de cada nivel, seis productos recientes, actualización manual y accesos sujetos a permisos. Los demás roles conservan su dashboard anterior.

Para probar: reiniciar Catálogo/Inventario (8082) y recargar el frontend. No requiere migración ni cambios de roles.
