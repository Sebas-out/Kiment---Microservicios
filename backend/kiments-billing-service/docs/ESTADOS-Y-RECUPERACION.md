# Estados Fiscales, Máquina de Transiciones y Recuperación ante Fallos

## 1. Máquina de Estados de `InvoiceStatus`

```mermaid
stateDiagram-v2
    [*] --> PENDING : Tx1 Reserva correlativo y firma XML
    PENDING --> PROCESSING : Despacho síncrono / Resumen / Worker
    PROCESSING --> ACCEPTED : CDR Code=0 sin observaciones (o SIM-0)
    PROCESSING --> ACCEPTED_WITH_OBSERVATIONS : CDR Code=0 con Note 4000+
    PROCESSING --> REJECTED : Fault 2000-3999 o CDR != 0
    PROCESSING --> UNKNOWN : Timeout / Red / Fault transitorio / 1033
    PENDING --> SENT_PENDING_TICKET : Resumen Diario (sendSummary -> Ticket)
    PROCESSING --> SENT_PENDING_TICKET : Ticket recibido
    SENT_PENDING_TICKET --> ACCEPTED : getStatus -> statusCode=0 (CDR)
    SENT_PENDING_TICKET --> ACCEPTED_WITH_OBSERVATIONS : getStatus -> statusCode=0 + Note
    SENT_PENDING_TICKET --> REJECTED : getStatus -> statusCode=99
    SENT_PENDING_TICKET --> UNKNOWN : Timeout al consultar ticket
    UNKNOWN --> PROCESSING : Reconciliación / Retry
    UNKNOWN --> ACCEPTED : getStatusCdr / retry exitoso
    UNKNOWN --> ACCEPTED_WITH_OBSERVATIONS : getStatusCdr / retry con obs
    UNKNOWN --> REJECTED : getStatusCdr / retry rechazado definitivo
    UNKNOWN --> VOID_PENDING : Baja retomada
    UNKNOWN --> VOIDED : pollVoidTicket CDR baja aceptada
    ACCEPTED --> VOID_PENDING : Comunicación de Baja (RA) enviada
    ACCEPTED_WITH_OBSERVATIONS --> VOID_PENDING : Comunicación de Baja (RA) enviada
    VOID_PENDING --> VOIDED : Baja aceptada por SUNAT (statusCode=0)
    VOID_PENDING --> ACCEPTED : Baja rechazada por SUNAT (statusCode=99)
```

---

## 2. Reglas de Seguridad Transaccional

1. **Nunca mantener una transacción de BD abierta durante HTTP/SOAP**:
   - **Tx1 (`InvoicePersistenceTxService.prepareEmission`)** valida negocio, congela snapshot fiscal, asigna correlativo con `SELECT ... FOR UPDATE` sobre `billing.fiscal_series`, firma el XML, empaqueta el ZIP, persiste `billing.invoices` + `billing.idempotency_records` y **hace commit**.
   - **Comunicación SUNAT** (`SunatSoapGatewayAdapter`) se ejecuta **fuera** de toda transacción.
   - **Tx2 (`InvoicePersistenceTxService.applyDispatchOutcome`)** abre una transacción corta para guardar el resultado y el CDR.
2. **Separación de estado comercial y fiscal**:
   - Un rechazo fiscal (`REJECTED`) o estado incierto (`UNKNOWN`) **no anula la venta ni devuelve stock en MS-02/MS-03**.
3. **Nunca reutilizar ni saltar correlativos ante timeout (`UNKNOWN`)**:
   - Si ocurre timeout o error de red, el comprobante queda en `UNKNOWN` conservando su `series_code`, `correlative_number` y el ZIP exacto en almacenamiento.
   - En `PRODUCCION`, `reconcile` y `retry` consultan primero `getStatusCdr` en `billConsultService` para evitar duplicar envíos (error `1033`) antes de reintentar `sendBill`.
   - En `BETA`, dado que SUNAT no expone `billConsultService`, `retry` reenvía el mismo ZIP sin cambiar número.

---

## 3. Worker Persistente en PostgreSQL (`OutboxWorker`)

- Tabla `billing.outbox_jobs`: almacena trabajos `EMIT_BILL`, `RECONCILE_OR_RETRY_BILL`, `POLL_SUMMARY_TICKET`, `POLL_VOID_TICKET` y `NOTIFY_MS03_STATUS`.
- **Seguridad transaccional y multi-instancia (sin self-invocation):**
  - `OutboxWorker` delega `claimBatch`, `markCompleted`, `markFailedPermanent` y `reschedule` en el bean Spring `OutboxTxService` (y `DailySummaryTxService` / `VoidCommunicationTxService` para lotes), evitando por completo llamadas internas que evadan el proxy `@Transactional`.
  - `claimBatch` libera primero locks vencidos (`locked_until < now()`) para recuperación tras caídas de proceso/reinicios y reclama filas pendientes con `PESSIMISTIC_WRITE` (`FOR UPDATE`) asignando un `workerId` único por instancia.
  - Ante timeout o HTTP `5xx` HTML transitorio durante `EMIT_BILL` / `RECONCILE_OR_RETRY_BILL`, `recordUncertainWithoutEnqueue` actualiza el comprobante a `UNKNOWN` conservando correlativo y el propio job actual se reprograma sin duplicar filas en `outbox_jobs`.
  - Si la configuración de la empresa cambia de `environment` (`BETA` <-> `PRODUCCION`) después de emitido el documento, `OutboxWorker` detiene el job como `FAILED_PERMANENT` e `InvoiceReconciliationService` devuelve `409 ENVIRONMENT_MISMATCH_FOR_DOCUMENT` para impedir cualquier envío cruzado.
- **Guardia para boletas en Resumen Diario:**
  - `POST /api/v1/invoices/{id}/retry` rechaza boletas con `dispatchMode = RESUMEN_DIARIO` (`422 SUMMARY_MANAGED_INVOICE`) para no enviarlas por error vía `sendBill`.
- **Backoff exponencial + jitter:**
  - `delay = min(600, 10 * 2^(attempt-1)) + random(1..5)` segundos hasta `max_attempts = 6`, pasando luego a `FAILED_PERMANENT`.
- **Sin JWT personales:** El worker **nunca** guarda ni reutiliza tokens de usuario; autentica contra SUNAT con las credenciales SOL cifradas en BD y contra MS-03 con `X-Service-Token`.


## Cierre de recuperación — 02/12/2026
El circuito persistente se aplica en executeSoapCall: primer envío, resumen,
baja y consultas usan la misma protección por ambiente/destino. No usa comprobantes
ficticios para verificar disponibilidad. Tras 5 fallos abre 300s; las pruebas
half-open están limitadas por lease y requieren 2 respuestas satisfactorias.
GET /api/v1/invoices/{id}/recovery muestra fase, próxima acción, atención y
alerta/plazo. POST /api/v1/invoices/{id}/recovery/{jobId}/reactivate requiere
ADMIN + SUNAT_CONFIG_MANAGE; verifica pertenencia, registra auditoría y solo
acepta PAUSED_ATTENTION. No cambia correlativo, XML, ni estado UNKNOWN.
Los trabajos de comprobantes revisan su plazo antes de reclamar: vencidos
sin incertidumbre se pausan; UNKNOWN sigue permitiendo consulta, nunca reenvío.
No existe ampliación automática de plazos por indisponibilidad de SUNAT.
Fuentes consultadas: https://www.sunat.gob.pe/legislacion/superin/2026/000048-2026.pdf
https://cpe.sunat.gob.pe/informacion_general/preguntas_frecuentes
https://orientacion.sunat.gob.pe/04-resumen-diario-boleta-de-venta-electronica
El frontend todavía no presenta estas alertas; consumir el endpoint en la
fase de integración. Producción permanece deshabilitada.
