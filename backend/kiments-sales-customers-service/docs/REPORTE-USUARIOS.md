# Reporte de usuarios

Frontend: /reportes/usuarios, menú Reportes → Usuarios. Requiere REPORT_READ. Conserva Administración → Usuarios para administrar cuentas.

GET /api/v1/reports/sales/users?from=YYYY-MM-DD&to=YYYY-MM-DD&branchId=UUID

- Hoy por defecto, America/Lima; rango inclusivo local con límite superior exclusivo del día siguiente. Hasta 366 días y sin fechas futuras.
- Sucursal resuelta por BranchSecurityService; no se permite consultar todas a usuarios sin asignación. REPORT_READ se valida en controlador y BFF.
- users: sellerId, sellerName, amount, sales, average, cancellations, cancelledAmount. Usuarios con ventas CONFIRMED o CANCELLED del período, agrupados por UUID (nombres iguales no se fusionan). No incluye cuentas sin movimientos ni borradores.
- amount/sales/average: solo confirmadas. Ticket promedio = monto / cantidad, redondeado a dos decimales; cero cuando no hay ventas confirmadas.
- Anulaciones atribuidas al vendedor de la venta, no a cancelledBy. El rango y la evolución usan created_at de la venta; no fecha de cancelación ni estado SUNAT.
- daily: date, sellerId, amount, sales, cancellations, cancelledAmount. Solo líderes: unión de los cinco principales por cada métrica de evolución (máximo veinte usuarios). Desempate estable por UUID textual, igual al frontend. El navegador completa días vacíos con cero y selecciona cinco series según métrica.
- El BFF resuelve nombres históricos con UUID cuando ya dispone de autorización USER_READ, sin cambiar snapshots ni conceder nuevos permisos.

Se agregan en SQL dos consultas dentro de una lectura consistente, sin enviar el historial completo al navegador. Rankings visuales muestran hasta diez usuarios; evolución diaria cinco, con leyendas interactivas. Importes en soles.

Despliegue: reiniciar Ventas/Clientes (8083) y actualizar/recargar frontend. No requiere migraciones, cambios en Auth/Catálogo/Facturación ni modificaciones de datos existentes.
