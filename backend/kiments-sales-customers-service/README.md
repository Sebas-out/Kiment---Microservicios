# KIMENTS POS — MS-03 Ventas y Clientes Service

Microservicio backend desarrollado en **Java 21** y **Spring Boot 3.5.16** para la gestión integral de ventas POS, clientes, cotizaciones comerciales, métodos de pago, correlativos comerciales y reportes del ecosistema **KIMENTS POS**.

---

## 1. Contexto y Arquitectura

* **Nombre / ArtifactId:** `kiments-sales-customers-service`
* **Grupo / Base Package:** `com.kiments.salescustomers`
* **Puerto local predeterminado:** `8083`
* **Base de datos:** PostgreSQL (`kiments_db`), schema aislado `sales`
* **Usuario de base de datos:** `kiments_sales`
* **Migraciones:** Flyway (`sales.flyway_schema_history`)
* **Validación JPA:** `hibernate.ddl-auto: validate`
* **Seguridad:** OAuth2 Resource Server con RS256 y JWKS emitido por `MS-01 Auth Service`

### Aislamiento de Schemas en PostgreSQL
El ecosistema utiliza una única base de datos PostgreSQL particionada lógicamente por esquemas independientes:
* `auth`: Autenticación, usuarios, roles y sucursales.
* `catalog_inventory`: Productos, variantes, categorías, fotografías y existencias físicas.
* `sales`: Clientes, cotizaciones, ventas comerciales, pagos, series comerciales y reportes (**este servicio**).
* `billing`: Facturación electrónica SUNAT (futuro microservicio MS-04).

> **Regla de oro:** No existen foreign keys ni relaciones JPA directas entre schemas. Toda comunicación inter-servicio se realiza a través de contratos de API REST limpios mediante el patrón Puertos y Adaptadores.

---

## 2. Requisitos Previos

* **JDK 21** (Eclipse Temurin recomendado)
* **Maven 3.9+** (o el wrapper `./mvnw` incluido)
* **PostgreSQL 15+** con la base de datos `kiments_db` creada
* **MS-01 Auth Service** ejecutándose en el puerto `8080` (o JWKS simulado)
* **MS-02 Catalog & Inventory Service** ejecutándose en el puerto `8082`

---

## 3. Configuración del Entorno (.env)

Copie el archivo de plantilla `.env.example` como `.env` (o defina las variables en su shell/entorno):

```powershell
Copy-Item .env.example .env
```

### Variables de Configuración Principales

| Variable | Valor por Defecto | Descripción |
|---|---|---|
| `PORT` | `8083` | Puerto HTTP del servicio |
| `DB_HOST` | `localhost` | Host de PostgreSQL |
| `DB_PORT` | `5432` | Puerto de PostgreSQL |
| `DB_NAME` | `kiments_db` | Nombre de la base de datos compartida |
| `DB_USER` | `kiments_sales` | Usuario dedicado para el esquema `sales` |
| `DB_PASSWORD` | *(secreto local)* | Contraseña del usuario de BD |
| `AUTH_JWKS_URI` | `http://localhost:8080/api/v1/auth/jwks` | Endpoint de claves públicas RSA |
| `AUTH_ISSUER` | `https://kiments-auth-service` | Issuer exacto emitido por Auth |
| `AUTH_AUDIENCE` | `kiments-api,kiments-auth` | Audiencias autorizadas |
| `AUTH_ME_URI` | `http://localhost:8080/api/v1/auth/me` | Validación remota opcional de sesión |
| `CATALOG_BASE_URI`| `http://localhost:8082` | URL base de Catálogo e Inventario (MS-02) |
| `BILLING_BASE_URI`| `http://localhost:8084` | URL base de Facturación (MS-04 futuro) |
| `BILLING_ENABLED` | `false` | Habilita integración fiscal cuando MS-04 esté listo |
| `CORS_ORIGINS` | `http://localhost:3000` | Orígenes permitidos (Frontend Next.js) |

---

## 4. Instrucciones de Arranque en PowerShell

### 4.1. Preparar usuario y schema en PostgreSQL (una sola vez)
Conéctese como superusuario o administrador a PostgreSQL y ejecute:

```sql
CREATE USER kiments_sales WITH PASSWORD 'cordex2026';
CREATE SCHEMA IF NOT EXISTS sales AUTHORIZATION kiments_sales;
GRANT ALL PRIVILEGES ON SCHEMA sales TO kiments_sales;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA sales TO kiments_sales;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA sales TO kiments_sales;
```

### 4.2. Compilación y Pruebas Unitarias
En una consola PowerShell:

```powershell
# Compilar proyecto y ejecutar la suite completa de pruebas
.\mvnw clean test

# Empaquetar el artefacto ejecutable (saltando tests rápidos si se desea)
.\mvnw package -DskipTests
```

### 4.3. Ejecución de la Aplicación en Modo Desarrollo
```powershell
# Ejecutar con perfil de desarrollo activo
.\mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

O ejecutando directamente el JAR generado:
```powershell
java -jar target/kiments-sales-customers-service-0.1.0.jar --spring.profiles.active=dev
```

### 4.4. Verificación de Salud y Documentación OpenAPI
Una vez iniciado el servicio:
* **Health Check:** [http://localhost:8083/actuator/health](http://localhost:8083/actuator/health)
* **Swagger UI:** [http://localhost:8083/swagger-ui.html](http://localhost:8083/swagger-ui.html)
* **OpenAPI Docs JSON:** [http://localhost:8083/v3/api-docs](http://localhost:8083/v3/api-docs)

---

## 5. Módulos y Capacidades Implementadas

1. **Clientes (`customers`):**
   * Cliente genérico del sistema inmutable (`00000000-0000-0000-0000-000000000001`).
   * Registro rápido por celular para agilizar ventas en caja.
   * Validación estricta de formatos (DNI 8 dígitos, RUC 11 dígitos, CE y Pasaporte 6-12 alfanuméricos).
   * Restricción única de documento mediante índice parcial (permite documentos nulos/vacíos sin colisión).
   * Eliminación lógica manteniendo trazabilidad histórica.
   * Resumen de compras y ventas históricas por cliente.

2. **Métodos de Pago (`payments`):**
   * Métodos con código estable y nombre editable (`EFECTIVO`, `YAPE`, `PLIN`, `TRANSFERENCIA`, `TARJETA`).
   * Cuentas bancarias y referencias asociadas por método.
   * Configuración y requisitos operativos por sucursal (`requireOperationCode`, `requireOperationDate`, `requireOperationTime`).
   * Endpoint de opciones de caja `/api/v1/pos/payment-options?branchId=...`.

3. **Series y Numeración (`numbering`):**
   * Series comerciales internas: `NOTA_DE_VENTA` y `COTIZACION`.
   * Rechazo explícito de series fiscales (`BOLETA`, `FACTURA`) con error `FISCAL_SERIES_NOT_MANAGED`.
   * Asignación atómica de correlativo mediante bloqueo pesimista `PESSIMISTIC_WRITE` (sin huecos concurrentes ni `synchronized`).
   * Inmutabilidad de serie y prohibición de retroceso de numeración tras su primer uso.

4. **Ventas POS (`sales`):**
   * Previsualización de venta sin persistencia ni reserva de stock (`POST /preview`).
   * Algoritmo de distribución proporcional de descuentos que preserva exactamente los céntimos (*Largest Remainder Method*).
   * Snapshots inmutables de cliente, producto, variante, color, talla, precios, vendedor y sucursal.
   * Confirmación distribuida e idempotente con cabecera `Idempotency-Key`.
   * Anulación con reversión física de stock.
   * Historial con filtros dinámicos y paginación según alcance por sucursal.
   * Auditoría de correcciones de pago.

5. **Cotizaciones (`quotations`):**
   * Emisión a clientes identificados con contacto válido (prohíbe cliente genérico).
   * No reserva ni descuenta stock físico.
   * Conversión atómica a venta definitiva preservando precios cotizados.

6. **Documentos PDF (`documents`):**
   * Generación en memoria con OpenPDF:
     * Ticket de caja (rollo 80mm): `/api/v1/sales/{id}/documents/pdf?format=TICKET_80`
     * Documento A4: `/api/v1/sales/{id}/documents/pdf?format=A4`
     * Cotización A4: `/api/v1/quotations/{id}/documents/pdf`
   * Indicación explícita de "NOTA DE VENTA INTERNA (DOCUMENTO NO FISCAL)".

7. **Reportes Comerciales (`reports`):**
   * KPIs en tiempo real: Ventas del día, ventas del mes, ticket promedio, comprobantes emitidos y anulados.
   * Calendario comercial en zona horaria `America/Lima` (UTC en persistencia).
   * Gráficos de tendencia diaria, desglose por tipo de comprobante, por estado y por sucursal.
   * Exportación completa a Excel (.xlsx) con dos hojas ("Detalle Ventas" e "Items Venta"), valores numéricos y sanitización contra inyección de fórmulas.

---

## 6. Dependencias Críticas Externas

| Dependencia | Servicio Propietario | Estado Actual | Comportamiento en MS-03 |
|---|---|---|---|
| `POST /api/v1/stock/sales/deduct` | MS-02 Catálogo e Inventario | **Pendiente en MS-02** | MS-03 implementa `InventoryClientPort` y adaptador HTTP real. Al confirmar venta, si el endpoint no existe en MS-02 responde `503 INVENTORY_CONTRACT_UNAVAILABLE` y la venta queda en estado recuperable. |
| `POST /api/v1/stock/sales/return` | MS-02 Catálogo e Inventario | **Pendiente en MS-02** | Requerido al anular ventas que descontaron stock. |
| `GET /api/v1/branches/directory` | MS-01 Auth Service | **Pendiente en MS-01** | Actualmente los endpoints `/branches` de Auth exigen `ADMIN` y `BRANCH_READ`, bloqueando a cajeros operativos. |
| Emisión Fiscal SUNAT | MS-04 Facturación | **Pendiente de despliegue** | Si se solicita `BOLETA` o `FACTURA`, MS-03 rechaza la petición con `BILLING_SERVICE_UNAVAILABLE` antes de descontar stock. |

Consulte la carpeta `docs/` para detalles de contratos y especificaciones:
* [Arquitectura y Modelo Relacional](docs/ARQUITECTURA-Y-MODELO-RELACIONAL.md)
* [Matriz de Endpoints y Permisos](docs/MATRIZ-ENDPOINTS-Y-PERMISOS.md)
* [Contratos de Servicios Externos](docs/CONTRATOS-SERVICIOS-EXTERNOS.md)
* [Mapa de Integración Frontend](docs/MAPA-INTEGRACION-FRONTEND.md)
* [Estados y Recuperación de Operaciones](docs/ESTADOS-Y-RECUPERACION-OPERACIONES.md)
* [Lista de Dependencias Pendientes](docs/DEPENDENCIAS-PENDIENTES.md)
