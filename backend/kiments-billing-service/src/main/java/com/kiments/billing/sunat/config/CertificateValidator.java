package com.kiments.billing.sunat.config;

import com.kiments.billing.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Enumeration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class CertificateValidator {

    private static final Pattern ELEVEN_DIGITS = Pattern.compile("\\b(\\d{11})\\b");

    public record ValidatedCertificate(
            String alias,
            PrivateKey privateKey,
            X509Certificate certificate,
            String serialNumber,
            String subjectDn,
            String issuerDn,
            Instant validFrom,
            Instant validUntil,
            boolean rucMatchedOrUnspecified,
            String detectedRuc
    ) {}

    public ValidatedCertificate validateAndLoad(byte[] pfxBytes, String password, String expectedCompanyRuc) {
        if (pfxBytes == null || pfxBytes.length == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_CERTIFICATE", "El archivo del certificado está vacío");
        }
        if (password == null || password.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CERTIFICATE_PASSWORD_REQUIRED",
                    "La contraseña del certificado digital es obligatoria");
        }

        try {
            KeyStore ks = KeyStore.getInstance("PKCS12");
            ks.load(new ByteArrayInputStream(pfxBytes), password.toCharArray());

            String matchedAlias = null;
            PrivateKey privateKey = null;
            X509Certificate x509 = null;

            Enumeration<String> aliases = ks.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                if (ks.isKeyEntry(alias)) {
                    var key = ks.getKey(alias, password.toCharArray());
                    Certificate cert = ks.getCertificate(alias);
                    if (key instanceof PrivateKey pk && cert instanceof X509Certificate xc) {
                        matchedAlias = alias;
                        privateKey = pk;
                        x509 = xc;
                        break;
                    }
                }
            }

            if (privateKey == null || x509 == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "CERTIFICATE_MISSING_PRIVATE_KEY",
                        "El archivo PKCS#12 (.pfx/.p12) no contiene una clave privada y certificado X.509 válidos");
            }

            try {
                x509.checkValidity();
            } catch (CertificateExpiredException ex) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CERTIFICATE_EXPIRED",
                        "El certificado digital ha expirado el " + x509.getNotAfter().toInstant());
            } catch (CertificateNotYetValidException ex) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CERTIFICATE_NOT_YET_VALID",
                        "El certificado digital aún no entra en vigencia");
            }

            String subjectDn = x509.getSubjectX500Principal().getName();
            String issuerDn = x509.getIssuerX500Principal().getName();
            String detectedRuc = extractRuc(subjectDn);
            boolean rucOk = detectedRuc == null || expectedCompanyRuc == null || detectedRuc.equals(expectedCompanyRuc);

            return new ValidatedCertificate(
                    matchedAlias,
                    privateKey,
                    x509,
                    x509.getSerialNumber().toString(16),
                    subjectDn,
                    issuerDn,
                    x509.getNotBefore().toInstant(),
                    x509.getNotAfter().toInstant(),
                    rucOk,
                    detectedRuc
            );
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CERTIFICATE_OR_PASSWORD",
                    "No se pudo abrir el certificado .pfx/.p12: verifique que el archivo no esté corrupto y la contraseña sea correcta");
        }
    }

    private String extractRuc(String subjectDn) {
        if (subjectDn == null) {
            return null;
        }
        Matcher matcher = ELEVEN_DIGITS.matcher(subjectDn);
        while (matcher.find()) {
            String candidate = matcher.group(1);
            if (candidate.startsWith("10") || candidate.startsWith("15")
                    || candidate.startsWith("16") || candidate.startsWith("17")
                    || candidate.startsWith("20")) {
                return candidate;
            }
        }
        return null;
    }
}
