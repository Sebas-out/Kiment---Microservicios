# Fuentes Oficiales SUNAT y Decisiones Normativas

**Fecha de consulta:** `2026-12-01`
**Modalidad implementada:** **SEE del Contribuyente** (Sistema de Emisión Electrónica desde los Sistemas del Contribuyente — SOAP UBL 2.1).

---

## 1. URLs Oficiales Consultadas

| Recurso | URL Oficial | Propósito en la Implementación |
|---|---|---|
| Portal de Guías y Manuales CPE | `https://cpe.sunat.gob.pe/guias-y-manuales` | Guías de elaboración UBL 2.1, estructuras XML, XSD, XSL y reglas de validación vigentes. |
| Guías, Manuales y Servicios Web | `https://orientacion.sunat.gob.pe/guias-manuales-y-servicios-web` | Endpoints SOAP de `billService` (BETA y PRODUCCION) y `billConsultService` (PRODUCCION). |
| Servicio Beta UBL 2.1 | `https://cpe.sunat.gob.pe/noticias/servicio-beta-para-realizar-pruebas-ubl-21` | Pautas de pruebas en `e-beta.sunat.gob.pe`, uso de credenciales `[RUC]MODDATOS` / `MODDATOS` y certificado de pruebas. |
| WSDL Envío BETA | `https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService?wsdl` | Métodos `sendBill`, `sendSummary`, `getStatus` en entorno de pruebas. *(Endpoint SOAP sin `?wsdl`)* |
| WSDL Envío PRODUCCIÓN | `https://e-factura.sunat.gob.pe/ol-ti-itcpfegem/billService?wsdl` | Métodos `sendBill`, `sendSummary`, `getStatus` en producción. *(Endpoint SOAP sin `?wsdl`)* |
| WSDL Consulta CDR PRODUCCIÓN | `https://e-factura.sunat.gob.pe/ol-it-wsconscpegem/billConsultService?wsdl` | Método `getStatusCdr` para recuperar CDR ante timeouts. **No existe equivalente publicado en BETA.** |

> **Nota sobre fechas y verificación del portal (`2026-12-01`):** El portal `orientacion.sunat.gob.pe/guias-manuales-y-servicios-web` responde `HTTP 200` manteniendo las URLs SOAP SEE del Contribuyente (`billService` BETA/PRODUCCION y `billConsultService` PRODUCCION), y el WSDL vivo `https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService?wsdl` fue verificado directamente el `2026-12-01` (`sendBill`, `sendSummary`, `getStatus`, `getStatusAR`, `sendPack`). El portal `cpe.sunat.gob.pe/guias-y-manuales` devuelve bloqueo WAF (`HTTP 403/5xx`) ante clientes automatizados, por lo que no se descargaron sus `.zip` propietarios ni se eludió ninguna protección antibot. Para Factura (`01`), Boleta (`03`) y CDR (`ApplicationResponse`) se versionaron los esquemas oficiales OASIS UBL 2.1 OS (`2013-11-04`, `https://docs.oasis-open.org/ubl/os-UBL-2.1/xsd/`) en `src/main/resources/xsd/ubl21/` y se validaron Factura `01`, Boleta `03` y Resumen Diario `RC` directamente contra `billService` BETA el `2026-12-01`.

---

## 2. Modalidad Soportada vs Otras Modalidades SUNAT

| Modalidad SUNAT | Tecnología | Soportada en MS-04 | Cuándo sería necesaria otra modalidad |
|---|---|---|---|
| **SEE del Contribuyente** | SOAP 1.1 (`billService`) + WS-Security UsernameToken + UBL 2.1 firmado XMLDSig | **SÍ (Implementada)** | — |
| **OSE (Operador de Servicios Electrónicos)** | SOAP hacia endpoint del OSE autorizado | No (requeriría nuevo adaptador `SunatGatewayPort`) | Obligatoria si la empresa supera el umbral de ingresos anuales dispuesto por SUNAT (PRICO / sujetos obligados a OSE) o decide delegar validación en un OSE. |
| **PSE (Proveedor de Servicios Electrónicos)** | API del proveedor tercero | No | Si la empresa terceriza firma, emisión y custodia con un PSE autorizado. |
| **GRE (Guías de Remisión Electrónica)** | API REST OAuth2 (`api-seguridad.sunat.gob.pe` + `api-cpe.sunat.gob.pe`) | No (fuera de alcance) | Cuando el negocio requiera emitir Guías de Remisión Electrónica (`09` / `31`) para traslado de mercadería. Aquí aplican `tokenUrl`, `cpeUrl`, `clientId`, `clientSecret`. |

---

## 3. Reglas Oficiales Aplicadas en la Implementación

1. **Estándar XML UBL 2.1 (`Invoice-2`)**:
   - `UBLVersionID = 2.1`, `CustomizationID = 2.0`.
   - Catálogo 01 (`InvoiceTypeCode`): `01` Factura, `03` Boleta de Venta.
   - Catálogo 51 (`ProfileID` y `listID` en `InvoiceTypeCode`): `0101` (Venta Interna).
   - Catálogo 02 (`DocumentCurrencyCode`): `PEN` (única moneda soportada en el MVP).
   - Catálogo 05 (`TaxScheme`): `1000` / `IGV` / `VAT`.
   - Catálogo 06 (Documento de identidad): `6` RUC, `1` DNI, `4` CE, `7` Pasaporte, `0` Sin documento (`-`).
   - Catálogo 07 (Afectación IGV): `10` Gravado - Operación Onerosa (única afectación soportada en el MVP; exoneradas `20`, inafectas `30` y exportación `40` se rechazan explícitamente).
   - Catálogo 16 (Tipo de precio unitario): `01` Precio unitario (incluye IGV).
   - Catálogo 52 (Leyenda): código `1000` (`SON ... CON XX/100 SOLES`).
2. **Series y Numeración Oficial**:
   - Facturas (`01`): 4 caracteres iniciando con `F` (`^F[A-Z0-9]{3}$`, ej. `F001`).
   - Boletas (`03`): 4 caracteres iniciando con `B` (`^B[A-Z0-9]{3}$`, ej. `B001`).
   - Correlativo numérico ascendente de 1 a `99999999` (formateado a 8 dígitos en el ID `F001-00000001`).
   - Nomenclatura oficial de archivo XML/ZIP: `[RUC]-[TIPO]-[SERIE]-[CORRELATIVO].xml/.zip` (ej. `20601234567-01-F001-00000001.zip`).
3. **Reglas de Receptor y Forma de Pago**:
   - **Factura (`01`)**: Obligatorio RUC (`6`) de 11 dígitos, razón social y dirección fiscal. Soporta `Contado` y `Credito` con cuotas (`Cuota001`, monto y `PaymentDueDate` posterior a fecha de emisión).
   - **Boleta (`03`)**: Si el importe total supera **S/ 700.00**, es obligatorio identificar al adquirente (`DNI`, `RUC`, `CE` o `PASAPORTE` + nombre). Para montos menores o iguales a S/ 700.00 se admite `SIN_DOCUMENTO` (`schemeID="0"`, ID `"-"`).
4. **Flujos de Boleta (`INDIVIDUAL` vs `RESUMEN_DIARIO`)**:
   - Soportamos ambas estrategias configurables (`boletaDispatchMode`):
     - `INDIVIDUAL` (`sendBill`): envía la Boleta directamente y obtiene CDR inmediato.
     - `RESUMEN_DIARIO` (`sendSummary` + `getStatus`): firma y almacena la Boleta en `PENDING` para agruparla en `SummaryDocuments` (`1.1`, `RC-YYYYMMDD-#####`) dentro del plazo de **7 días calendario** desde el día siguiente a la emisión.
5. **Comunicación de Baja (`VoidedDocuments` `1.0`, `RA-YYYYMMDD-#####`)**:
   - Aplica a Facturas (`01`) aceptadas que no hayan sido entregadas/otorgadas y dentro de los **7 días calendario** permitidos por SUNAT. Fuera de plazo o cuando el comprobante ya fue entregado, procede **Nota de Crédito (`07`)** (actualmente devuelve `501 CREDIT_NOTE_NOT_SUPPORTED`).
6. **Firma Digital y Código QR**:
   - Firma envuelta XMLDSig (`Enveloped Signature`) con canonicalización exclusiva `xml-exc-c14n#`, hash `SHA-256` y algoritmo `rsa-sha256` ubicada en `ext:UBLExtensions/ext:UBLExtension/ext:ExtensionContent` con `Id="SignatureSP"`.
   - Código QR (Anexo N° 6): `RUC|TIPO|SERIE|CORRELATIVO|IGV|TOTAL|FECHA_EMISION|TIPO_DOC_CLI|NUM_DOC_CLI|DIGEST_VALUE|SIGNATURE_VALUE`.
7. **Interpretación de Respuesta CDR (`ApplicationResponse`)**:
   - `ResponseCode = 0` sin `Note`: `ACCEPTED`.
   - `ResponseCode = 0` con `Note` (códigos `4000+`): `ACCEPTED_WITH_OBSERVATIONS` (comprobante válido ante SUNAT; las observaciones se registran para corrección contable).
   - `ResponseCode` / SOAP Fault `2000–3999`: `REJECTED` (no se reutiliza el correlativo ni se reintenta infinitamente).
   - Timeout / error de red / SOAP Fault `1033`: estado `UNKNOWN` (requiere conciliación vía `getStatusCdr` en producción antes de reenviar).

---

## 4. Limitaciones Conocidas del MVP

1. **Alcance tributario**: Solo operaciones gravadas (IGV 18% o tasa configurada, Catálogo 07 = `10`) en moneda `PEN` y tipo de operación `0101` (Venta Interna). Exonerado, inafecto, gratuito, exportación, detracción, percepción, ISC, ICBPER y moneda extranjera son rechazados explícitamente.
2. **Notas de Crédito (`07`) y Débito (`08`)**: Se reservó soporte en series fiscales (`NC_FACTURA`, `NC_BOLETA`, `ND_FACTURA`, `ND_BOLETA`), pero el endpoint `/api/v1/credit-notes` responde `501 CREDIT_NOTE_NOT_SUPPORTED` en esta entrega.
3. **Validación XSD local y brecha de esquemas SUNAT UBLPE**:
   - **Implementado y validado localmente:** `XmlSchemaValidator` valida toda Factura (`01`) y Boleta (`03`) UBL 2.1 contra los esquemas oficiales OASIS versionados en `src/main/resources/xsd/ubl21/maindoc/UBL-Invoice-2.1.xsd` y `common/*.xsd` (incluyendo `UBL-xmldsig-core-schema-2.1.xsd`), con resolución estrictamente local en classpath (`LocalClasspathXsdResolver`) y XXE/acceso externo bloqueado. También versiona `UBL-ApplicationResponse-2.1.xsd`.
   - **Brecha explícita en UBLPE (`SummaryDocuments` / `VoidedDocuments`):** Dado que `cpe.sunat.gob.pe/guias-y-manuales` está protegido con bloqueo WAF `HTTP 403/5xx`, los esquemas propietarios `UBLPE-SummaryDocuments-1.0.xsd` y `UBLPE-VoidedDocuments-1.0.xsd` no están empaquetados en el JAR; ambos lotes pasan validación estructural XMLDSig/namespaces/reglas SUNAT en `XmlSchemaValidator` y `SummaryDocuments 1.1` fue verificado mediante `sendSummary` real en SUNAT BETA (`<cbc:Percent>` exigido por error `2992`, `schemeAgencyName="PE:INEI"` verificado tras observación `4256`).
4. **No equivalencia con certificación u homologación:** Que `UBL-Invoice-2.1.xsd` y SUNAT BETA acepten un XML con CDR `ResponseCode=0` **no certifica, homologa ni autoriza** paso a PRODUCCION. Antes de activar PRODUCCION se requiere validación con los XSL vigentes descargados desde `cpe.sunat.gob.pe` y pruebas con certificado/credenciales SOL reales del contribuyente.
