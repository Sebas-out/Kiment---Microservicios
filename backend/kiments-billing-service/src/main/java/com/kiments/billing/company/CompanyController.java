package com.kiments.billing.company;

import com.kiments.billing.security.BranchSecurityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Empresa y Asignación Fiscal", description = "Gestión de la empresa emisora principal, logo y asignación fiscal por sucursal")
public class CompanyController {

    private final CompanyService service;
    private final BranchSecurityService securityService;

    public CompanyController(CompanyService service, BranchSecurityService securityService) {
        this.service = service;
        this.securityService = securityService;
    }

    @GetMapping("/company")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('COMPANY_MANAGE') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Obtener configuración de la empresa emisora principal")
    public ResponseEntity<CompanyDtos.CompanyResponse> getCompany() {
        return ResponseEntity.ok(service.getPrimaryCompany());
    }

    @PostMapping("/company")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('COMPANY_MANAGE')")
    @Operation(summary = "Registrar la empresa emisora principal")
    public ResponseEntity<CompanyDtos.CompanyResponse> createCompany(
            @Valid @RequestBody CompanyDtos.CreateCompanyRequest request) {
        CompanyDtos.CompanyResponse created = service.createPrimaryCompany(request, securityService.getCurrentUser());
        return ResponseEntity.created(URI.create("/api/v1/company")).body(created);
    }

    @PatchMapping("/company")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('COMPANY_MANAGE')")
    @Operation(summary = "Actualizar parcialmente los datos de la empresa emisora principal")
    public ResponseEntity<CompanyDtos.CompanyResponse> updateCompany(
            @Valid @RequestBody CompanyDtos.UpdateCompanyRequest request) {
        return ResponseEntity.ok(service.updatePrimaryCompany(request, securityService.getCurrentUser()));
    }

    @PostMapping(value = "/company/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('COMPANY_MANAGE')")
    @Operation(summary = "Subir o reemplazar el logo corporativo de la empresa (PNG, JPEG o WebP hasta 1.5 MB)")
    public ResponseEntity<CompanyDtos.CompanyResponse> uploadLogo(@RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(service.uploadLogo(file, securityService.getCurrentUser()));
    }

    @DeleteMapping("/company/logo")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('COMPANY_MANAGE')")
    public ResponseEntity<CompanyDtos.CompanyResponse> removeLogo(){return ResponseEntity.ok(service.removeLogo(securityService.getCurrentUser()));}

    @GetMapping("/company/logo")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('COMPANY_MANAGE') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Descargar bytes del logo corporativo configurado")
    public ResponseEntity<byte[]> downloadLogo() {
        CompanyService.LogoContent logo = service.getLogoContent();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(logo.contentType()))
                .body(logo.bytes());
    }

    @GetMapping("/branches/{branchId}/fiscal-settings")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('COMPANY_MANAGE') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Consultar asignación fiscal de una sucursal (sin acceder a tablas de Auth)")
    public ResponseEntity<CompanyDtos.BranchFiscalSettingResponse> getBranchSetting(@PathVariable UUID branchId) {
        return ResponseEntity.ok(service.getBranchFiscalSetting(branchId));
    }

    @PutMapping("/branches/{branchId}/fiscal-settings")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('COMPANY_MANAGE')")
    @Operation(summary = "Asignar o actualizar código de establecimiento SUNAT y habilitación fiscal de una sucursal")
    public ResponseEntity<CompanyDtos.BranchFiscalSettingResponse> upsertBranchSetting(
            @PathVariable UUID branchId,
            @Valid @RequestBody CompanyDtos.UpsertBranchFiscalSettingRequest request) {
        return ResponseEntity.ok(service.upsertBranchFiscalSetting(branchId, request, securityService.getCurrentUser()));
    }
}
