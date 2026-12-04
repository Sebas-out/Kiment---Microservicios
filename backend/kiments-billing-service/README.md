# KIMENTS MS-04 — Empresa y Facturación Electrónica (`kiments-billing-service`)

Microservicio de **Empresa emisora**, **Configuración SUNAT (SEE del Contribuyente)**, **Series fiscales**, y emisión electrónica de **Facturas (`01`)** y **Boletas de Venta (`03`)** UBL 2.1 para KIMENTS POS.

- **Puerto local:** `8084`
- **Esquema PostgreSQL:** `billing` (usuario técnico dedicado `kiments_billing`)
- **Stack:** Java 21, Spring Boot 3.5.16, Flyway, PostgreSQL, Spring Security OAuth2 Resource Server, OpenPDF, ZXing, Java 21 XMLDSig (`javax.xml.crypto.dsig`), Maven Wrapper.
- **OpenAPI / Swagger UI (perfil local):** `http://localhost:8084/swagger-ui.html` | `/v3/api-docs`
- **Actuator (exposición limitada):** `/actuator/health`, `/actuator/info`

> **Advertencia importante:** Este servicio usa `BETA` + `SIMULADO` por defecto. Que el servicio compile o que el entorno `BETA` acepte un XML **no significa** certificación, homologación ni autorización de producción ante SUNAT.

---

## 1. Requisitos previos

1. **Java 21** (JDK 21).
2. **PostgreSQL 16/17** (compartiendo instancia con `kiments_db` o dedicada, usando esquema aislado `billing`).
3. **Clave maestra AES-256** (`BILLING_CRYPTO_MASTER_KEY`, 32 bytes en Base64) para cifrado en reposo de clave SOL, password de certificado y `clientSecret`.
4. **MS-01 Auth** corriendo en `http://localhost:8080` para verificación de JWT RS256 vía JWKS.

---

## 2. Preparación de Base de Datos (Esquema y Usuario Técnico)

Ejecutar con rol DBA/superusuario el script de infraestructura:

```powershell
psql -h localhost -U postgres -d kiments_db -f .\db\infra\01_create_schema_and_user.sql
```

> Cambia la contraseña de `kiments_billing` antes de ejecutar en ambientes reales. Las tablas, índices y restricciones los crea automáticamente **Flyway** (`V1__init_billing_schema.sql`) al iniciar el servicio.

---

## 3. Comandos PowerShell Exactos

### Generar clave maestra de cifrado (32 bytes Base64)

```powershell
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
[Convert]::ToBase64String($bytes)
```

### Compilar y ejecutar suite de pruebas aisladas (H2 modo PostgreSQL + mocks SUNAT)

```powershell
Set-Location C:\Users\Bryan\Downloads\kiments-billing-service
.\mvnw.cmd clean test
```

### Ejecutar prueba opt-in contra SUNAT BETA real (volumen mínimo, datos ficticios)

```powershell
Set-Location C:\Users\Bryan\Downloads\kiments-billing-service
$env:RUN_SUNAT_BETA_TESTS = "true"
.\mvnw.cmd -Dtest=BetaSunatOptInTest test
```

### Empaquetar y arrancar localmente (perfil `local`, puerto `8084`)

```powershell
Set-Location C:\Users\Bryan\Downloads\kiments-billing-service
$env:PORT = "8084"
$env:SPRING_PROFILES_ACTIVE = "local"
$env:DB_HOST = "localhost"
$env:DB_PORT = "5432"
$env:DB_NAME = "kiments_db"
$env:DB_USER = "kiments_billing"
$env:DB_PASSWORD =CHANGE_ME
$env:AUTH_JWKS_URI = "http://localhost:8080/api/v1/auth/jwks"
$env:AUTH_ISSUER = "http://localhost:8080"
$env:AUTH_AUDIENCE = "kiments-api,kiments-auth"
$env:BILLING_CRYPTO_MASTER_KEY =CHANGE_ME
$env:INTERNAL_SERVICE_TOKEN =CHANGE_ME
$env:SUNAT_PRODUCTION_DEPLOYMENT_ALLOWED = "false"

.\mvnw.cmd spring-boot:run
```

---

## 4. Backup y Restauración

Dado que los XML firmados, ZIP, CDR y certificados `.pfx/.p12` residen en disco (`STORAGE_BASE_DIR`) y su metadata/hashes/correlativos en PostgreSQL (`billing`), **ambos deben respaldarse de forma sincronizada**:

```powershell
# 1. Respaldo lógico consistente del esquema billing
pg_dump -h localhost -U kiments_billing -d kiments_db -n billing -Fc -f "backup_billing_$(Get-Date -Format yyyyMMdd_HHmmss).dump"

# 2. Respaldo del directorio privado de artefactos (certificados, XML, ZIP, CDR, logos)
Compress-Archive -Path .\storage\billing\* -DestinationPath "backup_storage_$(Get-Date -Format yyyyMMdd_HHmmss).zip"
```

Para restaurar:
1. Restaurar primero PostgreSQL (`pg_restore -d kiments_db -n billing ...`).
2. Restaurar `STORAGE_BASE_DIR` conservando la misma `BILLING_CRYPTO_MASTER_KEY` (sin la clave maestra no se podrán descifrar las claves SOL ni contraseñas de certificados).
3. Verificar integridad comparando SHA-256 de `xml_sha256`, `zip_sha256`, `cdr_sha256`.

---

## 5. Documentación Técnica Incluida

- [`docs/FUENTES-SUNAT.md`](./docs/FUENTES-SUNAT.md) — Normativa oficial, catálogos, reglas UBL 2.1, modalidad SEE del Contribuyente vs OSE/GRE.
- [`docs/CONTRATO-API-FRONTEND.md`](./docs/CONTRATO-API-FRONTEND.md) — Contrato HTTP completo para Next.js BFF / Frontend y discrepancias resueltas.
- [`docs/CONTRATO-MS03.md`](./docs/CONTRATO-MS03.md) — Contrato exacto con Ventas/Clientes (`BillingClientPort`) y conversión de Notas de Venta.
- [`docs/ESTADOS-Y-RECUPERACION.md`](./docs/ESTADOS-Y-RECUPERACION.md) — Máquina de estados, `OutboxWorker`, manejo de timeouts y reconciliación.
- [`docs/CONFIGURACION-BETA-Y-PRODUCCION.md`](./docs/CONFIGURACION-BETA-Y-PRODUCCION.md) — Operación en BETA, requisitos de PRODUCCION y rotación de certificados.
- [`docs/MATRIZ-PERMISOS-Y-CAMBIOS-PENDIENTES.md`](./docs/MATRIZ-PERMISOS-Y-CAMBIOS-PENDIENTES.md) — Permisos RBAC y cambios exactos requeridos en Auth, Ventas y Frontend.
