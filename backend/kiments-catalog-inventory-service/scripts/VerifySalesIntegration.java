import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

public class VerifySalesIntegration {

    public static void main(String[] args) throws Exception {
        System.out.println("=================================================");
        System.out.println("  INICIANDO VERIFICACIÓN END-TO-END DE VENTAS     ");
        System.out.println("=================================================");

        // 1. Generar token de vendedor con autoridad SALE_CREATE, SALE_CANCEL, SALE_READ
        Path keyPath = Path.of(System.getenv("LOCALAPPDATA"), "Kiments", "auth-keys", "private.pem");
        String pem = Files.readString(keyPath);
        String b64 = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                        .replace("-----END PRIVATE KEY-----", "")
                        .replaceAll("\\s+", "");
        byte[] keyBytes = Base64.getDecoder().decode(b64);
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(keyBytes);
        KeyFactory kf = KeyFactory.getInstance("RSA");
        RSAPrivateKey privateKey = (RSAPrivateKey) kf.generatePrivate(spec);

        long now = Instant.now().getEpochSecond();
        long exp = now + 3600;
        UUID testUserId = UUID.fromString("ac4e9199-01ba-4ee0-98d6-fa7e10001fe4");
        UUID branchId = UUID.fromString("28f150c3-ce71-4f24-a107-25987569d772");
        UUID variantId = UUID.fromString("5b0598ee-9675-41ac-8dac-290d4c5c1508");

        String header = "{\"alg\":\"RS256\",\"typ\":\"JWT\",\"kid\":\"kiments-rsa-1\"}";
        String payload = "{"
                + "\"sub\":\"" + testUserId + "\","
                + "\"iss\":\"http://localhost:8080\","
                + "\"aud\":\"kiments-api\","
                + "\"iat\":" + now + ","
                + "\"nbf\":" + now + ","
                + "\"exp\":" + exp + ","
                + "\"jti\":\"" + UUID.randomUUID() + "\","
                + "\"role\":\"VENDEDOR\","
                + "\"branch_id\":\"" + branchId + "\","
                + "\"permissions\":[\"SALE_CREATE\",\"SALE_CANCEL\",\"SALE_READ\",\"STOCK_READ\"]"
                + "}";

        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        String signingInput = enc.encodeToString(header.getBytes("UTF-8")) + "." + enc.encodeToString(payload.getBytes("UTF-8"));
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(privateKey);
        signer.update(signingInput.getBytes("UTF-8"));
        String jwt = signingInput + "." + enc.encodeToString(signer.sign());

        HttpClient client = HttpClient.newHttpClient();

        UUID saleId = UUID.randomUUID();
        String idempotencyKeyDeduct = "TEST-IDEM-DEDUCT-" + UUID.randomUUID();
        String idempotencyKeyReturn = "TEST-IDEM-RETURN-" + UUID.randomUUID();

        // TEST 1: Insufficient stock (e.g., asking 9999 units)
        System.out.println("\n[TEST 1] Descuento con stock insuficiente (debe devolver 409 INSUFFICIENT_STOCK):");
        String badDeductJson = "{"
                + "\"saleId\":\"" + UUID.randomUUID() + "\","
                + "\"branchId\":\"" + branchId + "\","
                + "\"referenceCode\":\"V-TEST-BAD\","
                + "\"reason\":\"Test de stock insuficiente\","
                + "\"items\":[{\"variantId\":\"" + variantId + "\",\"quantity\":99999}]"
                + "}";

        HttpRequest reqBad = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:8082/api/v1/stock/sales/deduct"))
                .header("Authorization", "Bearer " + jwt)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", "TEST-BAD-" + UUID.randomUUID())
                .POST(HttpRequest.BodyPublishers.ofString(badDeductJson))
                .build();
        HttpResponse<String> respBad = client.send(reqBad, HttpResponse.BodyHandlers.ofString());
        System.out.println("Status: " + respBad.statusCode());
        System.out.println("Body: " + respBad.body());
        assert respBad.statusCode() == 409 : "Esperaba 409 pero obtuve " + respBad.statusCode();

        // TEST 2: Successful atomic deduct of 1 unit
        System.out.println("\n[TEST 2] Descuento atómico exitoso de 1 unidad:");
        String deductJson = "{"
                + "\"saleId\":\"" + saleId + "\","
                + "\"branchId\":\"" + branchId + "\","
                + "\"referenceCode\":\"V-TEST-001\","
                + "\"reason\":\"Venta de prueba automatizada\","
                + "\"items\":[{\"variantId\":\"" + variantId + "\",\"quantity\":1}]"
                + "}";

        HttpRequest reqDeduct = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:8082/api/v1/stock/sales/deduct"))
                .header("Authorization", "Bearer " + jwt)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", idempotencyKeyDeduct)
                .POST(HttpRequest.BodyPublishers.ofString(deductJson))
                .build();
        HttpResponse<String> respDeduct = client.send(reqDeduct, HttpResponse.BodyHandlers.ofString());
        System.out.println("Status: " + respDeduct.statusCode());
        System.out.println("Body: " + respDeduct.body());
        assert respDeduct.statusCode() == 200 : "Esperaba 200 pero obtuve " + respDeduct.statusCode();

        // TEST 3: Idempotent replay of same deduct request
        System.out.println("\n[TEST 3] Replay idempotente de descuento con la misma clave:");
        HttpResponse<String> respDeductReplay = client.send(reqDeduct, HttpResponse.BodyHandlers.ofString());
        System.out.println("Status: " + respDeductReplay.statusCode());
        System.out.println("Body: " + respDeductReplay.body());
        assert respDeductReplay.statusCode() == 200 : "Esperaba 200 en replay idempotente";

        // TEST 4: Query operation status -> DEDUCTED
        System.out.println("\n[TEST 4] Consultar estado de operación para la venta (debe ser DEDUCTED):");
        HttpRequest reqStatus = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:8082/api/v1/stock/sales/operations/" + saleId))
                .header("Authorization", "Bearer " + jwt)
                .GET()
                .build();
        HttpResponse<String> respStatus1 = client.send(reqStatus, HttpResponse.BodyHandlers.ofString());
        System.out.println("Status: " + respStatus1.statusCode());
        System.out.println("Body: " + respStatus1.body());
        assert respStatus1.statusCode() == 200 && respStatus1.body().contains("DEDUCTED") : "Esperaba estado DEDUCTED";

        // TEST 5: Return stock for cancelled sale
        System.out.println("\n[TEST 5] Devolución atómica de existencias por anulación:");
        String returnJson = "{"
                + "\"saleId\":\"" + saleId + "\","
                + "\"branchId\":\"" + branchId + "\","
                + "\"referenceCode\":\"V-TEST-001\","
                + "\"reason\":\"Anulación de prueba\","
                + "\"items\":[{\"variantId\":\"" + variantId + "\",\"quantity\":1}]"
                + "}";

        HttpRequest reqReturn = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:8082/api/v1/stock/sales/return"))
                .header("Authorization", "Bearer " + jwt)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", idempotencyKeyReturn)
                .POST(HttpRequest.BodyPublishers.ofString(returnJson))
                .build();
        HttpResponse<String> respReturn = client.send(reqReturn, HttpResponse.BodyHandlers.ofString());
        System.out.println("Status: " + respReturn.statusCode());
        System.out.println("Body: " + respReturn.body());
        assert respReturn.statusCode() == 200 : "Esperaba 200 en devolución";

        // TEST 6: Query operation status -> RETURNED
        System.out.println("\n[TEST 6] Consultar estado de operación tras anulación (debe ser RETURNED):");
        HttpResponse<String> respStatus2 = client.send(reqStatus, HttpResponse.BodyHandlers.ofString());
        System.out.println("Status: " + respStatus2.statusCode());
        System.out.println("Body: " + respStatus2.body());
        assert respStatus2.statusCode() == 200 && respStatus2.body().contains("RETURNED") : "Esperaba estado RETURNED";

        // TEST 7: Idempotent replay of return request
        System.out.println("\n[TEST 7] Replay idempotente de devolución con la misma clave:");
        HttpResponse<String> respReturnReplay = client.send(reqReturn, HttpResponse.BodyHandlers.ofString());
        System.out.println("Status: " + respReturnReplay.statusCode());
        System.out.println("Body: " + respReturnReplay.body());
        assert respReturnReplay.statusCode() == 200 : "Esperaba 200 en replay idempotente de devolución";

        System.out.println("\n=================================================");
        System.out.println("  ¡TODAS LAS PRUEBAS DE INTEGRACIÓN PASARON EXITOSAMENTE!");
        System.out.println("=================================================");
    }
}
