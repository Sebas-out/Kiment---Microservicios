# Reporte de Auditoría y Validación — MS-04 (`kiments-billing-service`)

**Fecha de validación:** `2026-12-01`  
**Alcance evaluado:** Empresa emisora, configuración SUNAT, certificados, series fiscales y emisión de Facturas (`01`) y Boletas (`03`) nacionales en `PEN` (`0101` gravadas).  
**Restricción cumplida:** No se modificaron Frontend, MS-01 Auth, MS-02 Catálogo ni MS-03 Ventas, ni se tocó `kiments_db` ni SUNAT PRODUCCION.

---

## 1. Hallazgos de Auditoría Encontrados y Corregidos

| # | Severidad | Hallazgo en Código Real | Corrección Aplicada | Verificación |
|---|---|---|---|---|
| 1 | Alta | **Self-invocation `@Transactional`** en `OutboxWorker` (`pollAndProcess` → `claimBatch`/`markCompleted`/`reschedule`), `DailySummaryService` y `VoidCommunicationService` evadía proxies AOP de Spring (`PESSIMISTIC_WRITE` sin proxy activo). | Extraídos beans dedicados `OutboxTxService`, `DailySummaryTxService` y `VoidCommunicationTxService`. `workerId` pasado a nivel de instancia en `OutboxWorker`. | `IsolatedPostgresVerificationTest` (2 workers concurrentes + recuperación de lock vencido) y `mvnw test`. |
| 2 | Media | **Transacción abierta en llamada HTTP externa:** `SunatConfigService.testConfig()` tenía `@Transactional(readOnly = true)` mientras ejecutaba `sunatGateway.checkWsdlReachability(...)`. | Lectura movida a `SunatConfigReadTxHelper.loadSnapshot()` y eliminación de `@Transactional` en `testConfig()`. | `AuditAndReconciliationRegressionTest` valida `isActualTransactionActive() == false` dentro del gateway. |
| 3 | Alta | **Posible fuga entre ambientes al cambiar configuración:** `OutboxWorker` e `InvoiceReconciliationService` resolvían el endpoint usando `cfg.getEnvironment()` en vez de validar contra `inv.getEnvironment()`. | Resolución estricta `resolveBillUrlForEnvironment(doc.getEnvironment())` + bloqueo explícito (`ENVIRONMENT_MISMATCH_FOR_DOCUMENT` / `FAILED_PERMANENT`) si `cfg.getEnvironment() != doc.getEnvironment()`. | `AuditAndReconciliationRegressionTest` verifica `verifyNoInteractions(sunatGateway)` y estado `FAILED_PERMANENT`. |
| 4 | Media | **Alcance amplio de `X-Service-Token`:** `ServiceTokenAuthenticationFilter` autenticaba cualquier ruta `/api/**`. | Restringido explícitamente a `/api/v1/invoices/**` (excepto `/void`) y `GET /api/v1/branches/*/fiscal-settings`. | `AuditAndReconciliationRegressionTest` (`401 Unauthorized` en `/company`, `/sunat/config`, `/fiscal-series`, `/summaries/*`, `/invoices/*/void`). |
| 5 | Alta | **`ext:ExtensionContent` vacío en XML simulado sin certificado:** `UblInvoiceBuilder` dejaba vacío `<ext:ExtensionContent/>` cuando no había certificado activo, violando `UBL-Invoice-2.1.xsd`. | `UblInvoiceBuilder.buildUnsignedInvoiceXml(inv, includeSignatureContainer)` omite `<ext:UBLExtensions>` en `SIMULADO` sin certificado (permitido por XSD). | `UblAndSignatureTest` e `IsolatedPostgresVerificationTest`. |
| 6 | Alta | **Reglas detectadas contra SUNAT BETA real:** Factura `01` devolvió observación `4256` por `@schemeAgencyName="INEI"`; `SummaryDocuments` devolvió rechazo `2992` por falta de `<cbc:Percent>` en `<cac:TaxCategory>`. | Corregido a `"PE:INEI"` en `UblInvoiceBuilder` y agregado `<cbc:Percent>` en `UblSummaryBuilder`. | Segunda prueba real SUNAT BETA: Factura `01` y Boleta `03` aceptadas sin observaciones (`ResponseCode=0`); `sendSummary` aceptado con ticket real. |
| 7 | Media | **Worker ante timeout y `getStatus` / HTTP 5xx HTML:** `OutboxWorker` dejaba el estado en `PENDING` al reprogramar `UncertainTransport`; `SunatSoapGatewayAdapter` trataba respuestas HTML 5xx/429 como error no transitorio; `InvoiceStatus.UNKNOWN` no permitía transicionar a `VOIDED`; `retry()` no bloqueaba boletas de `RESUMEN_DIARIO`. | Agregado `recordUncertainWithoutEnqueue`, detección HTTP 5xx/429 HTML como transitorio, `HttpClient.Version.HTTP_1_1`, transición `UNKNOWN -> VOID_PENDING/VOIDED` y guardia `SUMMARY_MANAGED_INVOICE`. | `AuditAndReconciliationRegressionTest`. |

---

## 2. Validación XML / XSD / Firma Digital

Distinción verificada en MS-04:
1. **XML bien formado y seguro (XXE deshabilitado):** `SecureXmlHelper` bloquea `DOCTYPE` y entidades externas en todo parseo.
2. **Validación contra XSD oficial:**
   - **Facturas (`01`), Boletas (`03`) y CDR (`ApplicationResponse`):** Validados localmente contra los esquemas oficiales **OASIS UBL 2.1** (`UBL-Invoice-2.1.xsd`, `UBL-ApplicationResponse-2.1.xsd` y 13 esquemas `common/*.xsd` incluyendo `UBL-xmldsig-core-schema-2.1.xsd`) versionados en `src/main/resources/xsd/ubl21/` mediante `XmlSchemaValidator` y `LocalClasspathXsdResolver` (sin descarga remota en runtime).
   - **Brecha documentada (`SummaryDocuments` / `VoidedDocuments`):** El portal `cpe.sunat.gob.pe/guias-y-manuales` responde bloqueo WAF (`HTTP 403/5xx`) ante descarga automatizada; por ello no se empaquetaron `UBLPE-SummaryDocuments-1.0.xsd` ni `UBLPE-VoidedDocuments-1.0.xsd`. Ambos documentos pasan validación DOM estructural + firma XMLDSig y reglas de negocio en `XmlSchemaValidator`, y `SummaryDocuments` fue probado contra SUNAT BETA real.
3. **Firma digital verificable:** `XmlDigitalSigner.verify(...)` valida criptográficamente cada firma `Enveloped RSA-SHA256` justo tras firmarla en Tx1.
4. **Cumplimiento de reglas SUNAT y aceptación BETA:** Probado en vivo contra `e-beta.sunat.gob.pe`.

---

## 3. Verificación Real en PostgreSQL 17.11 Aislado

Dado que el daemon de Docker no se encontraba en ejecución (`dockerDesktopLinuxEngine` inaccesible), se conservó `PostgresFlywayIntegrationTest` con `@Testcontainers(disabledWithoutDocker = true)` y se ejecutó `IsolatedPostgresVerificationTest` contra una **instancia temporal e independiente de PostgreSQL 17.11** inicializada en `target/pg-isolated` puerto **`55432`**, base **`kiments_billing_isolated`**, esquema **`billing`** (sin tocar `postgresql-x64-17` en `5432` ni `kiments_db`):

- **Flyway desde BD vacía:** `Successfully applied 1 migration to schema "billing", now at version v1 (execution time 00:00.094s)` + `spring.jpa.hibernate.ddl-auto=validate` exitoso.
- **Constraints e índices reales:** Rechazo por `ck_companies_ruc` y por índice único parcial `uq_active_series_default`.
- **Concurrencia real (`PESSIMISTIC_WRITE` / `FOR UPDATE`):** 10 hilos simultáneos generaron exactamente los correlativos `1..10` (`F001-00000001` .. `F001-00000010`) sin duplicados ni huecos.
- **Rollback ante error:** Error `COMMERCIAL_TOTALS_MISMATCH` revirtió la transacción dejando intacto el último correlativo; la siguiente emisión válida obtuvo el `11`.
- **Idempotencia y conflicto:** Misma `Idempotency-Key` reprodujo el mismo comprobante; payload alterado devolvió `409 IDEMPOTENCY_KEY_CONFLICT`; mismo `saleId` con otra clave devolvió `409 SALE_ALREADY_HAS_ACTIVE_INVOICE`.
- **Outbox multi-instancia y recuperación:** 2 instancias de `OutboxWorker` (`pg-worker-A`, `pg-worker-B`) procesaron concurrentemente 6 jobs sin doble ejecución; un job dejado artificialmente en `LOCKED` vencido (`locked_by = 'crashed-worker'`) fue liberado (`Worker pg-worker-B liberó 1 lock(s) vencido(s) de outbox`) y completado a `ACCEPTED` / `COMPLETED`.

### Cómo reproducir en PostgreSQL local aislado o Testcontainers
1. Con Docker activo: ejecutar `.\mvnw.cmd -B test -Dtest=PostgresFlywayIntegrationTest`.
2. Sin Docker (usando binarios PostgreSQL 17 en puerto distinto, ej. `55432`):
   - Crear un directorio temporal con `initdb.exe` + `pg_ctl.exe` en puerto `55432`, rol `kiments_billing` y BD `kiments_billing_isolated` con esquema `billing`.
   - Definir `$env:ISOLATED_PG_URL="jdbc:postgresql://127.0.0.1:55432/kiments_billing_isolated?currentSchema=billing"` y ejecutar `.\mvnw.cmd -B test -Dtest=IsolatedPostgresVerificationTest`.

---

## 4. Prueba Real Opt-In Contra SUNAT BETA

**Comando:** `$env:RUN_SUNAT_BETA_TESTS="true"; .\mvnw.cmd -B -o test -Dtest=BetaSunatOptInTest`  
**Endpoint exclusivo:** `https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService`  
**Datos ficticios:** RUC `20000000001`, usuario SOL `MODDATOS`/`MODDATOS`, certificado efímero PKCS#12 autogenerado para pruebas.

Resultados reales observados (`target/beta-evidence/beta-evidence-summary.txt`):
1. **WSDL BETA (`?wsdl`):** Alcanzable (`HTTP 200`).
2. **Factura electrónica `01` (`F001-00000001`, `sendBill`):** **Aceptada** por SUNAT BETA con CDR real (`ResponseCode = 0`, `La Factura numero F001-00000001, ha sido aceptada`, **0 observaciones** tras corregir `PE:INEI`).
3. **Boleta electrónica individual `03` (`B001-00000001`, `sendBill`):** **Aceptada** por SUNAT BETA con CDR real (`ResponseCode = 0`, `La Boleta numero B001-00000001, ha sido aceptada`, **0 observaciones**).
4. **Resumen Diario `RC-20261201-00001` (`sendSummary` + `getStatus`):**
   - `sendSummary` **aceptado** tras añadir `<cbc:Percent>18.00</cbc:Percent>`, devolviendo ticket real SUNAT `1796185451526`.
   - Al consultar `getStatus` en BETA, el endpoint BETA presentó comportamiento operativo intermitente real (inicialmente `HTTP 401 nginx/1.17.3` ante ráfagas menores a ~1.5s, y en el último sondeo `request timed out` a los 30s), clasificado correctamente por `SunatSoapGatewayAdapter` como `UncertainTransport(TIMEOUT, transientRetryable=true)`. No se fabricó ningún CDR ficticio de resumen.
5. **Observación sobre CDR de BETA:** El propio XML `ApplicationResponse` devuelto por SUNAT BETA contiene literales ficticios (`*Private key 'BetaPublicCert' not up*`, fecha con formato timestamp `2026-12-01T23:15:41` y orden `<cbc:Note>` previo a `<cac:SenderParty>`), propios del simulador BETA de SUNAT; en producción SUNAT firma un CDR válido según esquema.

---

## 5. Estado Honesto de Madurez

- **Listo para integrar en pruebas locales/BETA controladas** con MS-01 y MS-03 (actualizando antes el stub `BillingClientAdapter` de MS-03 y las pantallas de Frontend).
- **NO certificado, NO homologado y NO apto todavía para PRODUCCION** por:
  1. Falta validación local contra `UBLPE-SummaryDocuments-1.0.xsd`, `UBLPE-VoidedDocuments-1.0.xsd` y hojas XSL `2.1` oficiales descargadas manualmente desde `cpe.sunat.gob.pe/guias-y-manuales`.
  2. Falta ejecución en vivo de Comunicación de Baja (`RA`) + obtención exitosa de CDR de `getStatus` con certificado/credenciales reales en homologación SUNAT.
  3. Falta prueba end-to-end contra instancias reales de MS-01 Auth y MS-03 Ventas (todavía con stub).
  4. `PRODUCCION` permanece bloqueada explícitamente (`SUNAT_PRODUCTION_DEPLOYMENT_ALLOWED=false`).
