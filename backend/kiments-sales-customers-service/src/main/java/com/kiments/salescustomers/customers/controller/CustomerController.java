package com.kiments.salescustomers.customers.controller;

import com.kiments.salescustomers.customers.domain.DocumentType;
import com.kiments.salescustomers.customers.dto.CustomerDtos;
import com.kiments.salescustomers.customers.service.CustomerService;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.security.CurrentUser;
import com.kiments.salescustomers.shared.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/customers")
@Validated
@Tag(name = "Clientes", description = "Gestión de clientes, cliente genérico y cliente rápido por celular")
public class CustomerController {

    private final CustomerService service;
    private final BranchSecurityService securityService;

    public CustomerController(CustomerService service, BranchSecurityService securityService) {
        this.service = service;
        this.securityService = securityService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "Listar clientes paginados con filtros de búsqueda, documento y ordenación nativa")
    public ResponseEntity<PageResponse<CustomerDtos.Response>> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) DocumentType documentType,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String nameOrder,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(service.list(query, documentType, enabled, sortBy, sortDir, nameOrder, page, size));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('CUSTOMER_WRITE')")
    @Operation(summary = "Registrar nuevo cliente formal (DNI, RUC, CE, Pasaporte)")
    public ResponseEntity<CustomerDtos.Response> create(@Valid @RequestBody CustomerDtos.Create request) {
        CurrentUser user = securityService.getCurrentUser();
        CustomerDtos.Response created = service.create(request, user);
        return ResponseEntity.created(URI.create("/api/v1/customers/" + created.id())).body(created);
    }

    @PostMapping("/quick")
    @PreAuthorize("hasAuthority('CUSTOMER_WRITE')")
    @Operation(summary = "Registro o reutilización idempotente de cliente rápido por celular en caja POS")
    public ResponseEntity<CustomerDtos.QuickResponse> quickCreate(@Valid @RequestBody CustomerDtos.QuickCreate request) {
        CurrentUser user = securityService.getCurrentUser();
        CustomerDtos.QuickResponse result = service.quickCreate(request, user);
        if (result.created()) {
            return ResponseEntity.created(URI.create("/api/v1/customers/" + result.id())).body(result);
        }
        return ResponseEntity.ok(result);
    }

    @GetMapping("/generic")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Obtener el cliente genérico del sistema")
    public ResponseEntity<CustomerDtos.Response> getGeneric() {
        return ResponseEntity.ok(service.getGeneric());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "Obtener cliente por su identificador UUID")
    public ResponseEntity<CustomerDtos.Response> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_WRITE')")
    @Operation(summary = "Actualizar datos del cliente")
    public ResponseEntity<CustomerDtos.Response> update(
            @PathVariable UUID id,
            @Valid @RequestBody CustomerDtos.Update request) {
        CurrentUser user = securityService.getCurrentUser();
        return ResponseEntity.ok(service.update(id, request, user));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('CUSTOMER_WRITE')")
    @Operation(summary = "Activar o desactivar un cliente")
    public ResponseEntity<CustomerDtos.Response> changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody CustomerDtos.ChangeStatus request) {
        CurrentUser user = securityService.getCurrentUser();
        return ResponseEntity.ok(service.changeStatus(id, request.enabled(), user));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_WRITE')")
    @Operation(summary = "Eliminación lógica de un cliente")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        CurrentUser user = securityService.getCurrentUser();
        service.delete(id, user);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/purchase-summary")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "Obtener resumen histórico consolidado de compras del cliente (ticket promedio, total acumulado y última compra)")
    public ResponseEntity<CustomerDtos.PurchaseSummary> getPurchaseSummary(@PathVariable UUID id) {
        return ResponseEntity.ok(service.getPurchaseSummary(id));
    }

    @GetMapping("/{id}/sales")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "Listar ventas confirmadas asociadas al cliente")
    public ResponseEntity<PageResponse<SaleDtos.SaleResponse>> getCustomerSales(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(service.getCustomerSales(id, page, size));
    }
}
