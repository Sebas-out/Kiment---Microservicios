package com.kiments.billing.sunat.config;

import com.kiments.billing.security.BranchSecurityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/sunat")
@Tag(name = "Configuración SUNAT y Certificados", description = "Gestión segura de credenciales SOL, ambiente BETA/PRODUCCION y certificado .pfx/.p12")
public class SunatConfigController {

    private final SunatConfigService service;
    private final BranchSecurityService securityService;

    public SunatConfigController(SunatConfigService service, BranchSecurityService securityService) {
        this.service = service;
        this.securityService = securityService;
    }

    @GetMapping("/config")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SUNAT_CONFIG_MANAGE')")
    @Operation(summary = "Obtener metadatos públicos de configuración SUNAT (nunca expone secretos)")
    public ResponseEntity<SunatConfigDtos.SunatConfigResponse> getConfig() {
        return ResponseEntity.ok(service.getConfig());
    }

    @PutMapping("/config")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SUNAT_CONFIG_MANAGE')")
    @Operation(summary = "Guardar o actualizar configuración SUNAT (omitir secretos conserva los existentes)")
    public ResponseEntity<SunatConfigDtos.SunatConfigResponse> putConfig(
            @Valid @RequestBody SunatConfigDtos.UpdateSunatConfigRequest request) {
        return ResponseEntity.ok(service.upsertConfig(request, securityService.getCurrentUser()));
    }

    @PostMapping(value = "/certificate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SUNAT_CONFIG_MANAGE')")
    @Operation(summary = "Subir, validar y activar certificado digital .pfx/.p12 (rotación sin alterar documentos previos)")
    public ResponseEntity<SunatConfigDtos.CertificateMetadataResponse> uploadCertificate(
            @RequestParam("file") MultipartFile file,
            @RequestParam("password") String password) {
        return ResponseEntity.ok(service.uploadCertificate(file, password, securityService.getCurrentUser()));
    }

    @PostMapping("/config/test")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SUNAT_CONFIG_MANAGE')")
    @Operation(summary = "Validar configuración local y opcionalmente comprobar alcanzabilidad WSDL sin enviar comprobantes ficticios")
    public ResponseEntity<SunatConfigDtos.SunatConfigTestResponse> testConfig(
            @RequestBody(required = false) SunatConfigDtos.SunatConfigTestRequest request) {
        return ResponseEntity.ok(service.testConfig(request));
    }
}
