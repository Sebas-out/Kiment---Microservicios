# Imágenes locales de productos

Las fotos se guardan en `kiments-catalog-inventory-service/storage/catalog-images` al iniciar el backend desde su carpeta. La base de datos almacena sus referencias. No se necesita Drive ni almacenamiento en la nube.

El editor acepta JPG, PNG y WebP hasta 20 MB; el navegador las prepara a un máximo de 1600 píxeles por lado largo y envía PNG/JPEG de hasta 5 MB. WebP se convierte a JPEG para no depender de complementos de ImageIO en Java. El backend vuelve a decodificar y limpiar la imagen, mantiene nombres UUID y verifica permisos al servirla.

Flujo: Editar producto → Haz clic para subir imagen → elegir fotografía global o por color → Usar imágenes → Guardar producto. Cerrar sin guardar el producto descarta la selección.

`STORAGE_LOCAL_DIR` permite elegir otra carpeta persistente. Reiniciar no borra fotografías. Al cambiar de equipo o hacer una copia de seguridad, conservar tanto la base de datos como esta carpeta. El almacenamiento de CDR de Facturación es independiente.

Verificación: prueba JPA `ProductImageLocalStorageTest` con archivos temporales (subir, leer, reemplazar y volver a abrir almacenamiento); prueba de normalización WebP en Chrome y pruebas del payload multipart del frontend. No se crean productos de prueba en la base de datos del usuario.
