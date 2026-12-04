package com.kiments.billing.sunat.client;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.sunat.xml.CdrParser;
import com.kiments.billing.sunat.xml.SecureXmlHelper;
import com.kiments.billing.sunat.xml.ZipPackageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adaptador SOAP 1.1 oficial para SEE del Contribuyente (SUNAT).
 * Aplica WS-Security UsernameToken ([RUC][UsuarioSOL] + Password), protección anti-SSRF
 * y clasificación estricta de rechazos vs fallos inciertos de transporte.
 */
@Component
public class SunatSoapGatewayAdapter implements SunatGatewayPort {

    private static final Logger log = LoggerFactory.getLogger(SunatSoapGatewayAdapter.class);

    private static final Set<String> ALLOWED_SOAP_HOSTS = Set.of(
            "e-beta.sunat.gob.pe",
            "e-factura.sunat.gob.pe"
    );

    private static final Pattern FAULT_CODE_PATTERN = Pattern.compile("(\\d{4})");

    @org.springframework.beans.factory.annotation.Autowired(required=false) private com.kiments.billing.worker.SunatCircuitService circuit;
    private final HttpClient httpClient;
    private final Duration readTimeout;
    private final ZipPackageService zipService;
    private final CdrParser cdrParser;

    public SunatSoapGatewayAdapter(BillingProperties properties,
                                   ZipPackageService zipService,
                                   CdrParser cdrParser) {
        long connectMs = properties.sunat() != null && properties.sunat().connectTimeoutMs() > 0
                ? properties.sunat().connectTimeoutMs() : 10_000L;
        long readMs = properties.sunat() != null && properties.sunat().readTimeoutMs() > 0
                ? properties.sunat().readTimeoutMs() : 30_000L;

        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(connectMs))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.readTimeout = Duration.ofMillis(readMs);
        this.zipService = zipService;
        this.cdrParser = cdrParser;
    }

    @Override
    public SunatDispatchResult sendBill(DispatchRequest request) {
        String zipBase64 = Base64.getEncoder().encodeToString(request.zipBytes());
        String body = """
                <ser:sendBill>
                    <fileName>%s</fileName>
                    <contentFile>%s</contentFile>
                </ser:sendBill>
                """.formatted(escapeXml(request.zipFileName()), zipBase64);

        return executeSoapCall(request.endpointUrl(), request.ruc(), request.solUser(), request.solPassword(),
                "sendBill", body);
    }

    @Override
    public SunatDispatchResult sendSummary(DispatchRequest request) {
        String zipBase64 = Base64.getEncoder().encodeToString(request.zipBytes());
        String body = """
                <ser:sendSummary>
                    <fileName>%s</fileName>
                    <contentFile>%s</contentFile>
                </ser:sendSummary>
                """.formatted(escapeXml(request.zipFileName()), zipBase64);

        return executeSoapCall(request.endpointUrl(), request.ruc(), request.solUser(), request.solPassword(),
                "sendSummary", body);
    }

    @Override
    public SunatDispatchResult getStatus(String ticket, String endpointUrl, String ruc, String solUser, String solPassword) {
        String body = """
                <ser:getStatus>
                    <ticket>%s</ticket>
                </ser:getStatus>
                """.formatted(escapeXml(ticket));

        return executeSoapCall(endpointUrl, ruc, solUser, solPassword, "getStatus", body);
    }

    @Override
    public SunatDispatchResult getStatusCdr(CdrQueryRequest request) {
        String body = """
                <ser:getStatusCdr>
                    <rucComprobante>%s</rucComprobante>
                    <tipoComprobante>%s</tipoComprobante>
                    <serieComprobante>%s</serieComprobante>
                    <numeroComprobante>%d</numeroComprobante>
                </ser:getStatusCdr>
                """.formatted(
                escapeXml(request.ruc()),
                escapeXml(request.docTypeCode()),
                escapeXml(request.seriesCode()),
                request.correlativeNumber()
        );

        return executeSoapCall(request.consultEndpointUrl(), request.ruc(), request.solUser(), request.solPassword(),
                "getStatusCdr", body);
    }

    @Override
    public boolean checkWsdlReachability(String billEndpointUrl) {
        URI uri = validateAllowedSoapEndpoint(billEndpointUrl + "?wsdl");
        try {
            HttpRequest req = HttpRequest.newBuilder(uri)
                    .timeout(readTimeout)
                    .GET()
                    .build();
            HttpResponse<Void> resp = httpClient.send(req, HttpResponse.BodyHandlers.discarding());
            return resp.statusCode() >= 200 && resp.statusCode() < 400;
        } catch (Exception ex) {
            log.warn("No se pudo alcanzar WSDL SUNAT {}: {}", uri.getHost(), ex.getMessage());
            return false;
        }
    }

    protected SunatDispatchResult parseSoapResponseForTest(String operation, int statusCode, String responseXml) {
        return interpretSoapResponse(operation, statusCode, responseXml);
    }

    private SunatDispatchResult executeSoapCall(String endpointUrl,String ruc,String user,String password,String operation,String body) {
        URI uri=validateAllowedSoapEndpoint(endpointUrl);
        String key=(uri.getHost().equals("e-beta.sunat.gob.pe")?"BETA":"PRODUCCION")+":"+(operation.equals("getStatusCdr")?"CONSULT":"BILL");
        if(circuit!=null && !circuit.permit(key)) return new SunatDispatchResult.PreTransmissionFailure("CIRCUIT_OPEN","Destino temporalmente pausado",300L);
        var result=executeRawSoapCall(endpointUrl,ruc,user,password,operation,body);
        if(circuit!=null) {
            try { circuit.result(key,result instanceof SunatDispatchResult.PreTransmissionFailure || result instanceof SunatDispatchResult.ProviderTransientFailure || result instanceof SunatDispatchResult.UncertainTransport); }
            catch(RuntimeException ex){ log.warn("No se pudo actualizar circuito; resultado SOAP conservado"); }
        }
        return result;
    }

    private SunatDispatchResult executeRawSoapCall(String endpointUrl, String ruc, String solUser, String solPassword,
                                                String operation, String soapBodyContent) {
        URI uri = validateAllowedSoapEndpoint(endpointUrl);
        String wsseUsername = (ruc != null ? ruc.trim() : "") + (solUser != null ? solUser.trim() : "");
        String envelope = """
                <?xml version="1.0" encoding="UTF-8"?>
                <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/"
                                  xmlns:ser="http://service.sunat.gob.pe"
                                  xmlns:wsse="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd">
                    <soapenv:Header>
                        <wsse:Security>
                            <wsse:UsernameToken>
                                <wsse:Username>%s</wsse:Username>
                                <wsse:Password>%s</wsse:Password>
                            </wsse:UsernameToken>
                        </wsse:Security>
                    </soapenv:Header>
                    <soapenv:Body>
                        %s
                    </soapenv:Body>
                </soapenv:Envelope>
                """.formatted(escapeXml(wsseUsername), escapeXml(solPassword != null ? solPassword : ""), soapBodyContent);

        try {
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(readTimeout)
                    .header("Content-Type", "text/xml; charset=utf-8")
                    .header("SOAPAction", "")
                    .POST(HttpRequest.BodyPublishers.ofString(envelope, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            Long retryAfterSeconds = parseRetryAfterSeconds(response);
            return interpretSoapResponse(operation, response.statusCode(), response.body(), retryAfterSeconds);
        } catch (HttpConnectTimeoutException ex) {
            log.warn("Timeout de conexión previo al envío en {} hacia {}: {}", operation, uri.getHost(), ex.getMessage());
            return new SunatDispatchResult.PreTransmissionFailure("CONNECT_TIMEOUT",
                    "No se pudo conectar con SUNAT antes de transmitir: " + ex.getMessage(), null);
        } catch (HttpTimeoutException ex) {
            log.warn("Timeout de lectura tras iniciar envío en {} hacia {}: {}", operation, uri.getHost(), ex.getMessage());
            return new SunatDispatchResult.UncertainTransport("TIMEOUT",
                    "Tiempo de espera agotado tras iniciar comunicación con SUNAT; requiere conciliación antes de reenviar",
                    true, null);
        } catch (IOException ex) {
            if (isPreTransmissionCause(ex)) {
                log.warn("Fallo previo a transmitir en {} hacia {}: {}", operation, uri.getHost(), ex.getMessage());
                return new SunatDispatchResult.PreTransmissionFailure("PRE_TRANSMIT_IO",
                        "Fallo de red/DNS antes de transmitir a SUNAT: " + ex.getMessage(), null);
            }
            log.warn("Error de transporte incierto en llamada SOAP {} hacia {}: {}", operation, uri.getHost(), ex.getMessage());
            return new SunatDispatchResult.UncertainTransport("TRANSPORT_IO_ERROR",
                    "Error de red tras iniciar comunicación con SUNAT: " + ex.getMessage(), true, null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new SunatDispatchResult.UncertainTransport("INTERRUPTED",
                    "Llamada a SUNAT interrumpida", true, null);
        }
    }

    private SunatDispatchResult interpretSoapResponse(String operation, int httpStatus, String xml) {
        return interpretSoapResponse(operation, httpStatus, xml, null);
    }

    private SunatDispatchResult interpretSoapResponse(String operation, int httpStatus, String xml, Long retryAfterSeconds) {
        if (xml == null || xml.isBlank()) {
            if (httpStatus == 429) {
                return new SunatDispatchResult.ProviderTransientFailure("HTTP_429",
                        "SUNAT respondió HTTP 429 (límite de tasa)", retryAfterSeconds);
            }
            return new SunatDispatchResult.UncertainTransport("HTTP_" + httpStatus,
                    "Respuesta SOAP vacía (HTTP " + httpStatus + ")", httpStatus >= 500, retryAfterSeconds);
        }
        try {
            var dbf = SecureXmlHelper.newSecureDocumentBuilderFactory();
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

            // 1. Verificar SOAP Fault
            String faultCode = firstLocalText(doc, "faultcode");
            String faultString = firstLocalText(doc, "faultstring");
            if (faultCode != null || faultString != null) {
                return classifySoapFault(faultCode, faultString, retryAfterSeconds);
            }

            if (httpStatus == 429) {
                return new SunatDispatchResult.ProviderTransientFailure("HTTP_429",
                        "SUNAT limitó temporalmente las peticiones (HTTP 429)", retryAfterSeconds);
            }
            if (httpStatus >= 500) {
                return new SunatDispatchResult.UncertainTransport("HTTP_" + httpStatus,
                        "SUNAT devolvió HTTP " + httpStatus + " sin cuerpo Fault válido", true, retryAfterSeconds);
            }

            // 2. Interpretar según operación
            return switch (operation) {
                case "sendBill" -> handleCdrZipBase64(firstLocalText(doc, "applicationResponse"));
                case "getStatusCdr" -> {
                    String statusCode = firstLocalText(doc, "statusCode");
                    String content = firstLocalText(doc, "content");
                    if (content != null && !content.isBlank()) {
                        yield handleCdrZipBase64(content);
                    }
                    String statusMsg = firstLocalText(doc, "statusMessage");
                    yield new SunatDispatchResult.UncertainTransport(
                            statusCode != null ? statusCode : "CDR_NOT_FOUND",
                            statusMsg != null ? statusMsg : "SUNAT aún no registra CDR para el comprobante consultado",
                            false);
                }
                case "sendSummary" -> {
                    String ticket = firstLocalText(doc, "ticket");
                    if (ticket == null || ticket.isBlank()) {
                        yield new SunatDispatchResult.UncertainTransport("MISSING_TICKET",
                                "SUNAT no devolvió número de ticket", false);
                    }
                    yield new SunatDispatchResult.TicketReceived(ticket.trim());
                }
                case "getStatus" -> {
                    String statusCode = firstLocalText(doc, "statusCode");
                    String content = firstLocalText(doc, "content");
                    if ("98".equals(statusCode)) {
                        yield new SunatDispatchResult.TicketInProcess("98", "Resumen/Baja en proceso en SUNAT");
                    }
                    if ("0".equals(statusCode) || "99".equals(statusCode)) {
                        if (content != null && !content.isBlank()) {
                            yield handleCdrZipBase64(content);
                        }
                        if ("0".equals(statusCode)) {
                            yield new SunatDispatchResult.UncertainTransport("MISSING_STATUS_CONTENT",
                                    "Ticket reportó statusCode=0 pero sin contenido CDR", false);
                        }
                        yield new SunatDispatchResult.Rejected("99", "SUNAT procesó el lote con errores (sin CDR)", null, null);
                    }
                    yield new SunatDispatchResult.UncertainTransport(
                            statusCode != null ? statusCode : "UNKNOWN_STATUS",
                            "Estado de ticket no reconocido: " + statusCode, true);
                }
                default -> new SunatDispatchResult.UncertainTransport("UNSUPPORTED_OP", "Operación desconocida", false);
            };
        } catch (ApiException ex) {
            return new SunatDispatchResult.UncertainTransport(ex.getErrorCode(), ex.getMessage(), false);
        } catch (Exception ex) {
            String snippet = xml.replaceAll("\\s+", " ").trim();
            if (snippet.length() > 160) {
                snippet = snippet.substring(0, 160);
            }
            log.warn("Respuesta no XML de SUNAT en {} (HTTP {}): {}", operation, httpStatus, snippet);
            if (httpStatus == 429) {
                return new SunatDispatchResult.ProviderTransientFailure("HTTP_429",
                        "SUNAT devolvió HTTP 429 (demasiadas solicitudes)", retryAfterSeconds);
            }
            if (httpStatus >= 500) {
                return new SunatDispatchResult.UncertainTransport("HTTP_" + httpStatus,
                        "SUNAT devolvió HTTP " + httpStatus + " no-XML; requiere conciliación", true, retryAfterSeconds);
            }
            return new SunatDispatchResult.UncertainTransport("MALFORMED_SOAP_RESPONSE",
                    "Respuesta no XML de SUNAT (HTTP " + httpStatus + ")", false);
        }
    }

    private SunatDispatchResult handleCdrZipBase64(String base64Zip) {
        if (base64Zip == null || base64Zip.isBlank()) {
            return new SunatDispatchResult.UncertainTransport("EMPTY_APPLICATION_RESPONSE",
                    "SUNAT no adjuntó el archivo ZIP del CDR", false);
        }
        byte[] cdrZip = Base64.getDecoder().decode(base64Zip.replaceAll("\\s+", ""));
        byte[] cdrXml = zipService.extractCdrXml(cdrZip);
        CdrParser.ParsedCdr parsed = cdrParser.parse(cdrXml);

        if (parsed.accepted()) {
            return new SunatDispatchResult.Accepted(
                    parsed.responseCode(),
                    parsed.description(),
                    parsed.notes(),
                    cdrZip,
                    cdrXml
            );
        }
        return new SunatDispatchResult.Rejected(
                parsed.responseCode(),
                parsed.description(),
                cdrZip,
                cdrXml
        );
    }

    private SunatDispatchResult classifySoapFault(String faultCode, String faultString, Long retryAfterSeconds) {
        String combined = ((faultCode != null ? faultCode : "") + " " + (faultString != null ? faultString : "")).trim();
        String numericCode = extractFourDigitCode(combined);

        if (numericCode != null) {
            int codeNum = Integer.parseInt(numericCode);
            // 2000..3999: Rechazo definitivo por regla tributaria o estructura
            if (codeNum >= 2000 && codeNum <= 3999) {
                return new SunatDispatchResult.Rejected(numericCode, faultString, null, null);
            }
            // 1033: comprobante previamente registrado -> requiere reconciliación, nunca asumir aceptación ni reasignar número
            if (codeNum == 1033) {
                return new SunatDispatchResult.UncertainTransport("1033",
                        "SUNAT reportó 1033 (comprobante previamente registrado). Conciliar CDR antes de tomar acción.", false, null);
            }
            // 0100..0199: credenciales SOL / autenticación o error de configuración
            if (codeNum >= 100 && codeNum <= 199) {
                return new SunatDispatchResult.ConfigurationFailure(numericCode,
                        "Error de credenciales o configuración SUNAT (" + numericCode + "): " + faultString);
            }
            // 0200..0499: errores transitorios de plataforma/disponibilidad SUNAT
            if (codeNum >= 200 && codeNum <= 499) {
                return new SunatDispatchResult.ProviderTransientFailure(numericCode,
                        faultString != null ? faultString : "Error transitorio SUNAT " + numericCode,
                        retryAfterSeconds);
            }
        }
        // Otros faults desconocidos tras envío -> resultado incierto recuperable vía reconciliación
        return new SunatDispatchResult.UncertainTransport(
                numericCode != null ? numericCode : (faultCode != null ? faultCode : "SOAP_FAULT"),
                faultString != null ? faultString : "SOAP Fault recibido de SUNAT",
                true,
                retryAfterSeconds
        );
    }

    private Long parseRetryAfterSeconds(HttpResponse<?> response) {
        var opt = response.headers().firstValue("Retry-After");
        if (opt.isEmpty()) {
            return null;
        }
        String raw = opt.get().trim();
        if (!raw.matches("^\\d{1,6}$")) {
            return null;
        }
        long val = Long.parseLong(raw);
        return (val >= 1L && val <= 86_400L) ? val : null;
    }

    private boolean isPreTransmissionCause(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof ConnectException
                    || cur instanceof UnknownHostException
                    || cur instanceof UnresolvedAddressException
                    || cur instanceof HttpConnectTimeoutException) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    private String extractFourDigitCode(String text) {
        Matcher m = FAULT_CODE_PATTERN.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private URI validateAllowedSoapEndpoint(String endpointUrl) {
        if (endpointUrl == null || endpointUrl.isBlank()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SUNAT_ENDPOINT_MISSING",
                    "No se ha configurado el endpoint SUNAT para el ambiente seleccionado");
        }
        URI uri = URI.create(endpointUrl.trim());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || !ALLOWED_SOAP_HOSTS.contains(uri.getHost().toLowerCase())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SSRF_BLOCKED_ENDPOINT",
                    "Destino SOAP bloqueado: solo se permiten endpoints oficiales SUNAT");
        }
        return uri;
    }

    private String firstLocalText(Document doc, String localName) {
        NodeList list = doc.getElementsByTagNameNS("*", localName);
        if (list.getLength() > 0 && list.item(0).getTextContent() != null) {
            return list.item(0).getTextContent().trim();
        }
        NodeList fallback = doc.getElementsByTagName(localName);
        if (fallback.getLength() > 0 && fallback.item(0).getTextContent() != null) {
            return fallback.item(0).getTextContent().trim();
        }
        return null;
    }

    private String escapeXml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
