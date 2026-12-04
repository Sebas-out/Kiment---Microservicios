# Progreso de MS-04 (`kiments-billing-service`)

## Fase 1: Implementación Inicial Completada
- Arquitectura hexagonal pragmática en Java 21 + Spring Boot 3.5.16 (`puerto 8084`, esquema `billing`).
- Migración Flyway `V1__init_billing_schema.sql` (tablas `companies`, `sunat_configs`, `digital_certificates`, `branch_fiscal_settings`, `fiscal_series`, `invoices`, `invoice_lines`, `invoice_installments`, `daily_summaries`, `daily_summary_items`, `void_communications`, `void_communication_items`, `outbox_jobs`, `idempotency_records`, `audit_logs`).
- Seguridad JWT Resource Server + autenticación servicio-a-servicio (`X-Service-Token`), cifrado AES-256-GCM en reposo para credenciales SOL y contraseña `.pfx`/`.p12`, generación XML UBL 2.1, firma XMLDSig envuelta RSA-SHA256, PDF A4 y ticket 80mm con QR SUNAT.

## Fase 2: Auditoría Técnica, XSD Oficial, PostgreSQL 17 Aislado y SUNAT BETA (`2026-12-01`)
1. **Auditoría y corrección de bugs reales:**
   - Eliminación de *self-invocation* sobre `@Transactional` en `OutboxWorker` (`OutboxTxService`), `DailySummaryService` (`DailySummaryTxService`) y `VoidCommunicationService` (`VoidCommunicationTxService`).
   - Extracción de lectura transaccional en `SunatConfigReadTxHelper` para que `POST /api/v1/sunat/config/test` no mantenga conexiones de BD abiertas durante `checkWsdlReachability`.
   - Restricción estricta de rutas aceptadas por `X-Service-Token` en `ServiceTokenAuthenticationFilter` (solo `/api/v1/invoices/**` excepto `/void`, y `GET /api/v1/branches/*/fiscal-settings`).
   - Aislamiento estricto por ambiente en `OutboxWorker`, `InvoiceReconciliationService`, `DailySummaryService` y `VoidCommunicationService` bloqueando envíos cruzados si la configuración activa cambió de ambiente tras generar el documento.
   - Clasificación correcta de HTTP 5xx / 429 HTML no-XML en `SunatSoapGatewayAdapter`, manejo de timeouts transitorios en `OutboxWorker` (`recordUncertainWithoutEnqueue`), bloqueo de `retry` para boletas en `RESUMEN_DIARIO` y transición `UNKNOWN -> VOIDED` en `InvoiceStatus`.
   - Cambio de `schemeAgencyName` de `"INEI"` a `"PE:INEI"` en `UblInvoiceBuilder` (eliminó observación SUNAT `4256`) e incorporación de `<cbc:Percent>` en `<cac:TaxCategory>` dentro de `UblSummaryBuilder` (corrigió rechazo SUNAT `2992`).
   - Configuración de `HttpClient.Version.HTTP_1_1` en `SunatSoapGatewayAdapter` y omisión de `<ext:UBLExtensions>` vacía en XML simulados sin certificado (corrigió error XSD en `ext:ExtensionContent`).
2. **Validación XSD oficial OASIS UBL 2.1:**
   - Versionados localmente en `src/main/resources/xsd/ubl21/` e integrados mediante `XmlSchemaValidator` con `LocalClasspathXsdResolver` (cero red en runtime).
3. **Verificación real sobre PostgreSQL 17.11 aislado:**
   - Ejecutado sobre instancia temporal desechable en `127.0.0.1:55432/kiments_billing_isolated` (sin Docker disponible y sin tocar `kiments_db`).
4. **Verificación real opt-in contra SUNAT BETA:**
   - Ejecutada contra `https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService` con RUC `20000000001` y `MODDATOS`/`MODDATOS`.

## Siguiente Fase (Pendiente — Fuera de este alcance)
- Actualización del adaptador stub en `kiments-sales-customers-service` (MS-03) y pantallas de empresa/series/facturación en `kiments-frontend`.
- Descarga interactiva manual de `UBLPE-SummaryDocuments-1.0.xsd`, `UBLPE-VoidedDocuments-1.0.xsd` y hojas XSL 2.1 vigentes desde `cpe.sunat.gob.pe/guias-y-manuales` (actualmente bloqueado por WAF HTTP 403 ante automatización) antes de homologación.


## Continuación 2026-12-02 — EN CURSO, no desplegar
- Auth conserva reporte previo BillingIntegrationPreparationTest: 30/30 (no reejecutado por Codex).
- Reparados switches no exhaustivos al añadir nuevas variantes de SunatDispatchResult.
- Worker y retry manual bloquean reenvío de UNKNOWN sin reconciliación concluyente.
- Compilación principal superada durante mvnw test; suite NO aprobada: tests de HTTP bloqueados por permisos de sockets del entorno y AuditAndReconciliationRegressionTest falla por BillingProperties.sunat() nulo.
- Pendiente: integrar RecoveryPolicyCalculator, campos V2 de outbox, circuito, alertas/plazos verificados, seguridad por método HTTP, pruebas regresión y empaquetado final.
- No se modificaron datos reales ni se realizaron llamadas SUNAT.


## Recuperación integrada — 2026-12-02
- ConstructorBinding explícito en configuración SUNAT/Worker corrige configuración nula.
- Outbox aplica RecoveryPolicyCalculator: 60/300/900 segundos desde último fallo, luego 3600 + jitter; después de ventana operativa (168h configurable) pausa con atención, no rechazo fiscal.
- UNKNOWN nunca autoriza reenvío automático ni manual ciego; en producción se intenta obtener CDR antes. En BETA continúa pendiente sin usar producción.
- Circuito persistente por ambiente para sendBill del worker; 5 fallos abre 300 segundos y permite prueba limitada.
- GET /api/v1/invoices/{id}/recovery expone estado, próxima acción y atención, sin errores sensibles y con autorización de sucursal.
- Token técnico: GET de comprobantes y POST /invoices/emit; no retry/reconcile/void ni configuración.
- No se modificó frontend ni bases reales. No se llamó SUNAT.
- Límites: circuito aún no envuelve las llamadas síncronas iniciales ni consultas de tickets; plazos fiscales/alertas normativas y reactivación administrativa requieren validación adicional. 168h es límite operativo, NO plazo tributario.


## Cierre de esta etapa — 02/12/2026
Sustituye los pendientes de circuito y reactivación de los apartados anteriores:
- Circuito trasladado al adaptador SOAP: cubre envío inicial y consultas, también RC/RA.
- Reactivación administrativa con permisos, comprobación de pertenencia y auditoría.
- Alertas/plazos en trabajos de comprobantes, con pausa preventiva al vencimiento y conservación de UNKNOWN para consulta.
- Prueba PostgreSQL 17 aislado en 55432: migraciones Flyway (incluida V2), restricciones/concurrencia/outbox aprobados. Instancia detenida al terminar.
- Suite completa: 21 casos, 19 aprobados y 2 omitidos (Docker redundante y SUNAT BETA opt-in); sin fallos ni errores.
- RecoveryWorkflowTest comprueba circuito persistente, lease de half-open, cierre tras respuestas satisfactorias y reactivación de trabajos pausados.
- Sin cambios en frontend, Ventas, Auth ni datos reales. No se hicieron envíos SUNAT.
- Siguiente fase: integración MS-03 y frontend. Las alertas aún deben visualizarse en esas pantallas.
