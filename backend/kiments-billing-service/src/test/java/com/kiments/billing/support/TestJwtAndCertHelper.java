package com.kiments.billing.support;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

public final class TestJwtAndCertHelper {

    private TestJwtAndCertHelper() {}

    public record GeneratedPfx(byte[] pfxBytes, String password) {}

    /**
     * Genera un keystore PKCS#12 (.p12) exclusivo para pruebas usando la herramienta keytool del JDK 21.
     */
    public static GeneratedPfx generateTestPfx(Path tempDir, String ruc, String password) throws Exception {
        Path p12Path = tempDir.resolve("test-cert-" + UUID.randomUUID() + ".p12");
        String keytoolBin = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").toLowerCase().contains("win") ? "keytool.exe" : "keytool").toString();

        ProcessBuilder pb = new ProcessBuilder(
                keytoolBin,
                "-genkeypair",
                "-alias", "kiments-test",
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-sigalg", "SHA256withRSA",
                "-storetype", "PKCS12",
                "-keystore", p12Path.toAbsolutePath().toString(),
                "-storepass", password,
                "-keypass", password,
                "-validity", "365",
                "-dname", "CN=KIMENTS TEST SAC, SERIALNUMBER=" + ruc + ", O=KIMENTS, L=Lima, C=PE"
        );
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String output = new String(p.getInputStream().readAllBytes());
        int exit = p.waitFor();
        if (exit != 0) {
            throw new IllegalStateException("keytool falló (exit=" + exit + "): " + output);
        }
        return new GeneratedPfx(Files.readAllBytes(p12Path), password);
    }
}
