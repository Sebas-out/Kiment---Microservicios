# Empresa y logo compartidos

La empresa principal de Facturación es la fuente de identidad para Sucursales y la barra lateral. Se muestra nombre comercial (o razón social) y RUC; no se escribe una asociación ficticia en Auth. Cada sucursal conserva dirección, ubigeo y establecimiento propios, y su configuración fiscal continúa en `/branches/{id}/fiscal-settings`.

- `GET /api/v1/branding`: JWT autenticado; devuelve solamente `name`, `businessName`, `ruc`, `hasLogo`, `logoVersion` (hash del logo o versión). Sin claves SOL, certificados ni rutas privadas.
- `GET /api/v1/branding/logo`: imagen privada con JWT y `Cache-Control: no-store`.
- `POST /api/v1/company/logo`: carga autorizada existente. Devuelve versión actualizada después de flush.
- `DELETE /api/v1/company/logo`: ADMIN o COMPANY_MANAGE; retira metadatos y elimina archivo tras confirmar la transacción.

El frontend convierte los logos seleccionados PNG/JPEG/WebP a PNG acotado para impresión, actualiza la vista tras guardar e invalida URL mediante versión/hash. No se guardan imágenes ni credenciales en almacenamiento del navegador en el modo conectado.

Los PDF fiscales A4 y tickets usan el logo actual de la empresa. Conservan los datos fiscales capturados al emitir, XML y CDR. Las copias ya descargadas no cambian: se debe volver a descargar o imprimir.

MS-03 consulta branding con el JWT del usuario antes de abrir la transacción de lectura del PDF. Si Facturación no está disponible, mantiene la impresión interna con identidad de respaldo y sin logo. No se consulta SUNAT para imprimir.

Despliegue: actualizar frontend y reiniciar Facturación (8084) y Ventas/Clientes (8083), conservando variables y claves existentes. No requiere migración de datos.
