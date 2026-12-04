package com.kiments.salescustomers.payments.controller;

import com.kiments.salescustomers.payments.dto.PaymentDtos;
import com.kiments.salescustomers.payments.service.PaymentMethodService;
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
@RequestMapping("/api/v1/payment-methods")
@Validated
@Tag(name = "Métodos de Pago", description = "Gestión de métodos de pago y cuentas bancarias asociadas")
public class PaymentMethodController {

    private final PaymentMethodService service;
    private final BranchSecurityService securityService;

    public PaymentMethodController(PaymentMethodService service, BranchSecurityService securityService) {
        this.service = service;
        this.securityService = securityService;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Listar métodos de pago disponibles")
    public ResponseEntity<List<PaymentDtos.MethodResponse>> list(
            @RequestParam(required = false) Boolean enabled) {
        return ResponseEntity.ok(service.listMethods(enabled));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Crear nuevo método de pago (requiere ADMIN)")
    public ResponseEntity<PaymentDtos.MethodResponse> create(@Valid @RequestBody PaymentDtos.CreateMethod request) {
        CurrentUser user = securityService.getCurrentUser();
        PaymentDtos.MethodResponse created = service.createMethod(request, user);
        return ResponseEntity.created(URI.create("/api/v1/payment-methods/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Obtener método de pago por ID")
    public ResponseEntity<PaymentDtos.MethodResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(service.getMethodById(id));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Actualizar nombre o configuración del método de pago (requiere ADMIN)")
    public ResponseEntity<PaymentDtos.MethodResponse> update(
            @PathVariable UUID id,
            @Valid @RequestBody PaymentDtos.UpdateMethod request) {
        CurrentUser user = securityService.getCurrentUser();
        return ResponseEntity.ok(service.updateMethod(id, request, user));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activar o desactivar método de pago")
    public ResponseEntity<PaymentDtos.MethodResponse> changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody PaymentDtos.ChangeStatus request) {
        CurrentUser user = securityService.getCurrentUser();
        return ResponseEntity.ok(service.changeMethodStatus(id, request.enabled(), user));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Desactivar método de pago por eliminación lógica")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        CurrentUser user = securityService.getCurrentUser();
        service.deleteMethod(id, user);
        return ResponseEntity.noContent().build();
    }

    // --- Cuentas Bancarias / Referencias ---

    @GetMapping("/{id}/accounts")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Listar cuentas o referencias del método de pago")
    public ResponseEntity<List<PaymentDtos.AccountResponse>> listAccounts(@PathVariable UUID id) {
        return ResponseEntity.ok(service.listAccounts(id));
    }

    @PostMapping("/{id}/accounts")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Agregar cuenta o número de referencia al método de pago")
    public ResponseEntity<PaymentDtos.AccountResponse> createAccount(
            @PathVariable UUID id,
            @Valid @RequestBody PaymentDtos.CreateAccount request) {
        CurrentUser user = securityService.getCurrentUser();
        PaymentDtos.AccountResponse created = service.createAccount(id, request, user);
        return ResponseEntity.created(URI.create("/api/v1/payment-methods/" + id + "/accounts/" + created.id())).body(created);
    }

    @PatchMapping("/{id}/accounts/{accountId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Actualizar cuenta o número de referencia")
    public ResponseEntity<PaymentDtos.AccountResponse> updateAccount(
            @PathVariable UUID id,
            @PathVariable UUID accountId,
            @Valid @RequestBody PaymentDtos.UpdateAccount request) {
        CurrentUser user = securityService.getCurrentUser();
        return ResponseEntity.ok(service.updateAccount(id, accountId, request, user));
    }

    @DeleteMapping("/{id}/accounts/{accountId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Eliminar cuenta de un método de pago")
    public ResponseEntity<Void> deleteAccount(
            @PathVariable UUID id,
            @PathVariable UUID accountId) {
        CurrentUser user = securityService.getCurrentUser();
        service.deleteAccount(id, accountId, user);
        return ResponseEntity.noContent().build();
    }
}
