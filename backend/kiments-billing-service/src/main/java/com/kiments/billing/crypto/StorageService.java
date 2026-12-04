package com.kiments.billing.crypto;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.config.BillingProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.Set;

/**
 * Almacenamiento privado de artefactos (certificados .pfx/.p12, XML, ZIP, CDR, logos)
 * con prevención de path traversal y verificación de integridad SHA-256.
 */
@Service
public class StorageService {

    private final Path rootDir;

    public StorageService(BillingProperties properties) {
        String configured = properties.storage() != null && properties.storage().baseDir() != null
                ? properties.storage().baseDir()
                : "./storage/billing";
        this.rootDir = Path.of(configured).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.rootDir);
            restrictDirectoryPermissions(this.rootDir);
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo inicializar el directorio privado de almacenamiento", ex);
        }
    }

    public record StoredObject(String storageKey, String sha256) {}

    public StoredObject store(String relativeKey, byte[] content) {
        Path target = resolveSafe(relativeKey);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            restrictFilePermissions(target);
            return new StoredObject(relativeKey.replace('\\', '/'), sha256Hex(content));
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_WRITE_ERROR",
                    "No se pudo persistir el artefacto de facturación");
        }
    }

    public byte[] read(String storageKey) {
        Path target = resolveSafe(storageKey);
        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "ARTIFACT_NOT_FOUND",
                    "El artefacto solicitado no existe en el almacenamiento");
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_READ_ERROR",
                    "No se pudo leer el artefacto solicitado");
        }
    }

    public void deleteIfExists(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        Path target = resolveSafe(storageKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ignored) {
            // Limpieza best-effort
        }
    }

    public static String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(data));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private Path resolveSafe(String relativeKey) {
        if (relativeKey == null || relativeKey.isBlank() || relativeKey.contains("..")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STORAGE_KEY", "Clave de almacenamiento inválida");
        }
        Path resolved = rootDir.resolve(relativeKey).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STORAGE_KEY", "Ruta de almacenamiento fuera de raíz");
        }
        return resolved;
    }

    private void restrictDirectoryPermissions(Path dir) {
        try {
            if (dir.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Set<PosixFilePermission> perms = EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE
                );
                Files.setPosixFilePermissions(dir, perms);
            }
        } catch (IOException | UnsupportedOperationException ignored) {
        }
    }

    private void restrictFilePermissions(Path file) {
        try {
            if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Set<PosixFilePermission> perms = EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE
                );
                Files.setPosixFilePermissions(file, perms);
            }
        } catch (IOException | UnsupportedOperationException ignored) {
        }
    }
}
