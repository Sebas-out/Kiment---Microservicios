package com.kiments.billing.series;

import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.sunat.config.SunatEnvironment;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/fiscal-series")
@Tag(name = "Series Fiscales", description = "Gestión global de series y correlativos fiscales SUNAT por empresa, ambiente y tipo")
public class FiscalSeriesController {

    private final FiscalSeriesService service;
    private final BranchSecurityService securityService;

    public FiscalSeriesController(FiscalSeriesService service, BranchSecurityService securityService) {
        this.service = service;
        this.securityService = securityService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('FISCAL_SERIES_MANAGE') or hasAuthority('INVOICE_READ') or hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Listar series fiscales (opcionalmente filtradas por ambiente BETA/PRODUCCION)")
    public ResponseEntity<List<FiscalSeriesDtos.FiscalSeriesResponse>> list(
            @RequestParam(required = false) SunatEnvironment environment) {
        return ResponseEntity.ok(service.list(environment));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('FISCAL_SERIES_MANAGE')")
    @Operation(summary = "Crear serie fiscal validada según formato oficial SUNAT")
    public ResponseEntity<FiscalSeriesDtos.FiscalSeriesResponse> create(
            @Valid @RequestBody FiscalSeriesDtos.CreateFiscalSeriesRequest request) {
        FiscalSeriesDtos.FiscalSeriesResponse created = service.create(request, securityService.getCurrentUser());
        return ResponseEntity.created(URI.create("/api/v1/fiscal-series/" + created.id())).body(created);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('FISCAL_SERIES_MANAGE')")
    @Operation(summary = "Actualizar serie fiscal (inmutable código/tipo tras el primer uso; correlativo no retrocede)")
    public ResponseEntity<FiscalSeriesDtos.FiscalSeriesResponse> update(
            @PathVariable UUID id,
            @Valid @RequestBody FiscalSeriesDtos.UpdateFiscalSeriesRequest request) {
        return ResponseEntity.ok(service.update(id, request, securityService.getCurrentUser()));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('FISCAL_SERIES_MANAGE')")
    @Operation(summary = "Activar o desactivar serie fiscal sin eliminar comprobantes históricos")
    public ResponseEntity<FiscalSeriesDtos.FiscalSeriesResponse> changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody FiscalSeriesDtos.ChangeSeriesStatusRequest request) {
        return ResponseEntity.ok(service.changeStatus(id, request.enabled(), securityService.getCurrentUser()));
    }
}
