# Reporte de clientes

Frontend /reportes/clientes; menú Reportes → Clientes. REPORT_READ en página, BFF y controlador. No cambia el módulo de gestión de clientes.

GET /api/v1/reports/sales/customers?from=YYYY-MM-DD&to=YYYY-MM-DD&branchId=UUID. Hoy por defecto, America/Lima, [inicio local, día siguiente al fin). Máximo 366 días, sin fechas futuras. BranchSecurityService aplica sucursal autorizada; sin asignación no se permite consultar todas.

Todas las métricas excluyen is_generic=true y solo consideran CONFIRMED. Identidad por customer_id, nunca por nombre/documento. No se descartan compras históricas por el estado actual habilitado/deshabilitado del cliente.

- Clientes compradores: personas distintas con compras en el período. Se evita llamarlos activos del registro para no confundir habilitados con compradores.
- Clientes nuevos del mes: clientes cuya primera compra confirmada en el ámbito consultado fue en el mes actual de Lima. Es independiente del rango elegido y no equivale a altas del registro.
- Recurrencia: compradores con al menos dos compras / compradores del período, porcentaje con dos decimales. Vacío => 0.
- Rankings: top 8 por frecuencia; top 6 por monto. Los demás importes se agrupan como Otros clientes para mantener total y porcentajes. Totales netos de sales.total, sin sumar joins que multipliquen comprobantes.
- Cohorte semanal: lunes locales explícitos, sin depender de configuración de semana de la base. Nuevos = compradores cuya primera compra pertenece a esa semana. Retorno = compradores con primera compra anterior al lunes; tasa = retorno / compradores únicos de la semana. Cada cliente cuenta una vez por semana aunque compre varias veces. Extremos del rango pueden ser semanas parciales; se rellenan semanas sin actividad con cero. La recurrencia de período y el retorno semanal son medidas distintas.
- RFM: frecuencia y monto de compras del período; recencia = días entre última compra y fecha final elegida. Se muestran hasta 200 clientes de mayor monto, con fecha de última compra y documento en tooltip. No es una clasificación predictiva ni un RFM de toda la vida del cliente.

Respuesta: totals {buyers,newThisMonth,recurrence,amount}, topPurchases/topAmount/rfm [{id,name,document,purchases,amount,recency,lastPurchase}], cohorts [{date,newCustomers,returningCustomers,returnRate}]. date es lunes local y lastPurchase es instante ISO.

Las consultas agregan en SQL y usan transacción de lectura consistente. El navegador recibe rankings y RFM limitados, no todo el historial. Sin nuevas migraciones ni cambios de Auth/Catálogo/Facturación. Reiniciar Ventas/Clientes (8083) y recargar frontend.
