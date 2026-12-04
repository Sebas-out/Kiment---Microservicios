# Configuración de Ambientes BETA y PRODUCCION — MS-04

## 1. Separación de `environment` vs `integrationMode`

| `environment` | `integrationMode` | Comportamiento real |
|---|---|---|
| `BETA` | `SIMULADO` | **Por defecto.** Todo se firma/empaqueta localmente y el adaptador simulado responde `SIM-0` **sin contactar a SUNAT** ni generar CDR oficial. PDFs llevan marca `MODO SIMULADO LOCAL — SIN VALIDEZ TRIBUTARIA`. |
| `BETA` | `REAL` | Llama realmente a `https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService` con Usuario SOL `[RUC]MODDATOS` / `MODDATOS` y certificado de pruebas. Devuelve CDR de pruebas SUNAT (sin validez tributaria). |
| `PRODUCCION` | `REAL` | Llama a `https://e-factura.sunat.gob.pe/ol-ti-itcpfegem/billService` y concilia CDR con `https://e-factura.sunat.gob.pe/ol-it-wsconscpegem/billConsultService`. |
| `PRODUCCION` | `SIMULADO` | **Bloqueado.** MS-04 rechaza activar `PRODUCCION` en modo `SIMULADO` (`422 PRODUCTION_REQUIRES_REAL_MODE`). |

---

## 2. Requisitos Obligatorios para Habilitar `PRODUCCION`

MS-04 bloquea el cambio a `PRODUCCION` salvo que se cumplan **simultáneamente**:
1. Usuario autenticado con `ROLE_ADMIN` o permiso `SUNAT_PRODUCTION_ENABLE`.
2. Variable de despliegue explícita `SUNAT_PRODUCTION_DEPLOYMENT_ALLOWED=true`.
3. Empresa principal registrada con `electronicEnabled = true`.
4. `integrationMode = REAL`.
5. Usuario SOL secundario real y Clave SOL cifrada configurados.
6. Certificado digital `.pfx`/`.p12` activo y vigente cargado y verificado.
7. Auditoría registrada automáticamente (`productionActivatedAt`, `productionActivatedBy`, `audit_logs`).

### Aislamiento entre ambientes
- Las series fiscales (`billing.fiscal_series`) están particionadas por `environment`.
- Cada comprobante (`billing.invoices`), resumen (`billing.daily_summaries`) y baja (`billing.void_communications`) congela inmutablemente su `environment`, `integrationMode`, certificado y datos del emisor al generarse.
- **Nunca** se reenvían documentos emitidos en `BETA` hacia `PRODUCCION`: tanto `OutboxWorker` como `InvoiceReconciliationService`, `DailySummaryService` y `VoidCommunicationService` resuelven URLs estrictamente por el `environment` del documento y bloquean la operación (`409 ENVIRONMENT_MISMATCH_FOR_DOCUMENT` / `FAILED_PERMANENT` en outbox) si la configuración activa cambió de ambiente respecto al documento pendiente.

---

## 3. Cifrado en Reposo y Rotación de Certificados

- **Cifrado en reposo:** AES-256-GCM con IV aleatorio de 12 bytes y tag de 128 bits. La clave maestra de 32 bytes reside exclusivamente en `BILLING_CRYPTO_MASTER_KEY` (fuera de PostgreSQL y del código fuente).
- **Rotación de certificados (`.pfx` / `.p12`):**
  - Al subir un nuevo certificado en `POST /api/v1/sunat/certificate`, MS-04 valida el PKCS#12, la contraseña, la clave privada, las fechas de vigencia y compatibilidad de RUC (obligatoria en `PRODUCCION`).
  - Almacena el nuevo archivo en ruta privada, desactiva el registro anterior (`active = false`) y activa el nuevo (`active = true`).
  - Todos los comprobantes previos mantienen su `certificate_id`, XML firmado y hashes históricos intactos sin alteración.
