package com.kiments.billing.crypto;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.config.BillingProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Cifrado autenticado AES-256-GCM en reposo para credenciales SOL y passwords de certificados.
 * La clave maestra se inyecta por variable de entorno (fuera de BD y repositorio).
 */
@Service
public class SecretEncryptionService {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey secretKey;
    private final String keyId;
    private final SecureRandom secureRandom = new SecureRandom();

    public SecretEncryptionService(BillingProperties properties) {
        String rawBase64 = properties.crypto() != null ? properties.crypto().masterKeyBase64() : null;
        this.keyId = properties.crypto() != null && properties.crypto().keyId() != null && !properties.crypto().keyId().isBlank()
                ? properties.crypto().keyId().trim()
                : "v1";

        if (rawBase64 == null || rawBase64.isBlank()) {
            this.secretKey = null;
        } else {
            byte[] decoded;
            try {
                decoded = Base64.getDecoder().decode(rawBase64.trim());
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException("BILLING_CRYPTO_MASTER_KEY no contiene Base64 válido", ex);
            }
            if (decoded.length != 32) {
                throw new IllegalStateException("BILLING_CRYPTO_MASTER_KEY debe tener exactamente 32 bytes (256 bits)");
            }
            this.secretKey = new SecretKeySpec(decoded, "AES");
        }
    }

    public boolean isConfigured() {
        return secretKey != null;
    }

    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return null;
        }
        SecretKey key = requireKey();
        try {
            byte[] iv = new byte[IV_LENGTH];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return keyId + ":" + Base64.getEncoder().encodeToString(iv) + ":" + Base64.getEncoder().encodeToString(encrypted);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Error cifrando secreto en reposo", ex);
        }
    }

    public String decrypt(String ciphertext) {
        if (ciphertext == null || ciphertext.isBlank()) {
            return null;
        }
        SecretKey key = requireKey();
        String[] parts = ciphertext.split(":", 3);
        if (parts.length != 3) {
            throw new IllegalStateException("Formato de secreto cifrado inválido");
        }
        try {
            byte[] iv = Base64.getDecoder().decode(parts[1]);
            byte[] encrypted = Base64.getDecoder().decode(parts[2]);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] decrypted = cipher.doFinal(encrypted);
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IllegalStateException("No se pudo descifrar el secreto almacenado; verifique BILLING_CRYPTO_MASTER_KEY", ex);
        }
    }

    private SecretKey requireKey() {
        if (secretKey == null) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "CRYPTO_MASTER_KEY_MISSING",
                    "La clave maestra BILLING_CRYPTO_MASTER_KEY no está configurada; no se pueden almacenar ni leer secretos."
            );
        }
        return secretKey;
    }
}
