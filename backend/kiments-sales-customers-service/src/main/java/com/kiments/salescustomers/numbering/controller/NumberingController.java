package com.kiments.salescustomers.numbering.controller;

import com.kiments.salescustomers.numbering.dto.NumberingDtos;
import com.kiments.salescustomers.numbering.service.NumberingService;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/numbering/series")
@Validated
@Tag(name = "Series y Numeración Comercial", description = "Administración de series y correlativos para NOTA_DE_VENTA y COTIZACION")
public class NumberingController {

    private final NumberingService service;
    private final BranchSecurityService securityService;

    public NumberingController(NumberingService service, BranchSecurityService securityService) {
        this.service = service;
        this.securityService = securityService;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Listar series comerciales configuradas con detalle de correlativo y campos editables")
    public ResponseEntity<List<NumberingDtos.SeriesResponse>> list() {
        return ResponseEntity.ok(service.list());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Crear nueva serie comercial interna (requiere ADMIN; rechaza series fiscales)")
    public ResponseEntity<NumberingDtos.SeriesResponse> create(@Valid @RequestBody NumberingDtos.CreateSeries request) {
        CurrentUser user = securityService.getCurrentUser();
        NumberingDtos.SeriesResponse created = service.create(request, user);
        return ResponseEntity.created(URI.create("/api/v1/numbering/series/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Obtener serie por ID")
    public ResponseEntity<NumberingDtos.SeriesResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Actualizar serie comercial (prohíbe cambiar código si ya fue usada y retroceder número)")
    public ResponseEntity<NumberingDtos.SeriesResponse> update(
            @PathVariable UUID id,
            @Valid @RequestBody NumberingDtos.UpdateSeries request) {
        CurrentUser user = securityService.getCurrentUser();
        return ResponseEntity.ok(service.update(id, request, user));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activar o desactivar serie comercial")
    public ResponseEntity<NumberingDtos.SeriesResponse> changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody NumberingDtos.ChangeStatus request) {
        CurrentUser user = securityService.getCurrentUser();
        return ResponseEntity.ok(service.changeStatus(id, request.enabled(), user));
    }
}
