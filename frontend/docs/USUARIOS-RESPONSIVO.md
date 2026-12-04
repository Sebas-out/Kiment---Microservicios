# Usuarios y adaptación móvil

Una fila completa abre el detalle con clic, Enter o Espacio. Los botones de editar, cambiar rol/sucursal y estado mantienen acciones independientes. El usuario seleccionado queda resaltado; cerrar el panel devuelve el foco al elemento de origen.

En pantallas amplias, el detalle permanece al costado y dispone de desplazamiento propio. En pantallas pequeñas aparece antes del listado y se desplaza a la vista al seleccionar una cuenta. El listado se presenta como tarjetas hasta 760 px; los filtros se apilan en teléfonos estrechos. Se ampliaron tipografías, fotos y objetivos táctiles.

Los límites compartidos de contenido, tablas, navegación móvil y campos de formulario evitan desbordamientos del contenedor principal. Los cambios son exclusivamente de frontend; no alteran endpoints, permisos ni datos.

Verificación: TypeScript, ESLint de los componentes, 100 pruebas de frontend y navegador con backend en memoria: selección desde la celda de rol, selección con teclado, edición independiente, panel lateral de escritorio y anchos 768/390/320 px, menú móvil y cero escrituras. No se usó la base de datos real.
