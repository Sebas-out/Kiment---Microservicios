package com.kiments.billing.sunat.xml;

import com.kiments.billing.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Empaquetado ZIP con nomenclatura oficial SUNAT y extracción segura de CDR
 * con protección contra ZIP bombs y path traversal.
 */
@Component
public class ZipPackageService {

    private static final int MAX_ENTRIES = 5;
    private static final int MAX_UNCOMPRESSED_BYTES = 10 * 1024 * 1024; // 10 MB

    public byte[] packSingleXml(String xmlFileName, byte[] xmlBytes) {
        if (xmlFileName == null || xmlFileName.contains("..") || xmlFileName.contains("/") || xmlFileName.contains("\\")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_XML_FILENAME", "Nombre de archivo XML inválido");
        }
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            ZipEntry entry = new ZipEntry(xmlFileName);
            zos.putNextEntry(entry);
            zos.write(xmlBytes);
            zos.closeEntry();
            zos.finish();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ZIP_PACK_ERROR",
                    "Error al empaquetar el archivo XML en formato ZIP");
        }
    }

    public byte[] extractCdrXml(byte[] zipBytes) {
        if (zipBytes == null || zipBytes.length == 0) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "EMPTY_CDR_ZIP", "La respuesta CDR de SUNAT llegó vacía");
        }
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            int entryCount = 0;
            long totalBytesRead = 0;
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ENTRIES) {
                    throw new ApiException(HttpStatus.BAD_GATEWAY, "UNSAFE_CDR_ZIP",
                            "El ZIP de respuesta excede el máximo de entradas permitidas");
                }
                String name = entry.getName();
                if (name.contains("..") || name.startsWith("/") || name.startsWith("\\")) {
                    throw new ApiException(HttpStatus.BAD_GATEWAY, "UNSAFE_CDR_ZIP",
                            "Entrada ZIP insegura (path traversal detectado)");
                }
                if (!entry.isDirectory() && name.toLowerCase().endsWith(".xml")) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buffer = new byte[4096];
                    int read;
                    while ((read = zis.read(buffer)) != -1) {
                        totalBytesRead += read;
                        if (totalBytesRead > MAX_UNCOMPRESSED_BYTES) {
                            throw new ApiException(HttpStatus.BAD_GATEWAY, "CDR_ZIP_BOMB_DETECTED",
                                    "El contenido descomprimido del CDR excede el límite seguro de 10 MB");
                        }
                        out.write(buffer, 0, read);
                    }
                    return out.toByteArray();
                }
                zis.closeEntry();
            }
            throw new ApiException(HttpStatus.BAD_GATEWAY, "CDR_XML_MISSING_IN_ZIP",
                    "El archivo ZIP devuelto no contiene un XML de Constancia de Recepción");
        } catch (ApiException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "CORRUPT_CDR_ZIP",
                    "No se pudo descomprimir el ZIP de respuesta de SUNAT");
        }
    }
}
