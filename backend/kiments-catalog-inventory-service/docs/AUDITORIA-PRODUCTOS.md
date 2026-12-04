# Auditoría de Productos

El backend registra `createdAt`, `updatedAt`, `createdBy` y `updatedBy` en productos. Los responsables son identificadores de usuario obtenidos de la sesión autenticada del servidor; no se reciben desde formularios. La API añade `createdBy` y `updatedBy` al detalle/listado sin eliminar ni cambiar los campos existentes. No se modifica ningún archivo del frontend.

La creación conserva su responsable y fecha original. Editar datos generales, estado, variantes o fotos actualiza el último editor y fecha. Leer un producto o descontar stock por una venta no modifica esta auditoría de catálogo. Las escrituras internas sin sesión se identifican como `SYSTEM`.

V4 añade ambas columnas obligatorias. Los productos previos mantienen sus fechas y demás datos; su autor anterior queda como `LEGACY_UNKNOWN` porque no se conoce. La primera edición autenticada registra el editor real sin atribuirle la creación histórica.

Aplicación: reiniciar Catálogo/Inventario (8082); Flyway ejecuta la migración. No hay pasos en el frontend ni cambios visuales. Realizar la copia habitual de la base de datos antes de actualizar un despliegue.

Verificación: pruebas JPA de creación, edición por otro usuario, lectura sin cambios, estado y productos históricos; regresión de almacenamiento de fotografías y suite de Catálogo.
