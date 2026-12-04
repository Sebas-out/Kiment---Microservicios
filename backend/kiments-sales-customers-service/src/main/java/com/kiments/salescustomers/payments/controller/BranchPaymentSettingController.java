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

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Validated
@Tag(name = "Configuración Comercial de Pagos por Sucursal", description = "Reglas operativas y opciones de pago activas en el POS")
public class BranchPaymentSettingController {

    private final PaymentMethodService service;
    private final BranchSecurityService securityService;

    public BranchPaymentSettingController(PaymentMethodService service, BranchSecurityService securityService) {
        this.service = service;
        this.securityService = securityService;
    }

    @GetMapping("/branches/{branchId}/payment-method-settings")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PAYMENT_READ')")
    @Operation(summary = "Consultar reglas de requisitos de pago para una sucursal")
    public ResponseEntity<List<PaymentDtos.BranchRuleResponse>> getSettings(@PathVariable UUID branchId) {
        securityService.enforceBranchAccess(branchId);
        return ResponseEntity.ok(service.getBranchSettings(branchId));
    }

    @PutMapping("/branches/{branchId}/payment-method-settings")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Actualizar configuración y requisitos de pago para una sucursal (requiere ADMIN)")
    public ResponseEntity<List<PaymentDtos.BranchRuleResponse>> updateSettings(
            @PathVariable UUID branchId,
            @Valid @RequestBody PaymentDtos.UpdateBranchRulesRequest request) {
        securityService.enforceBranchAccess(branchId);
        CurrentUser user = securityService.getCurrentUser();
        return ResponseEntity.ok(service.updateBranchSettings(branchId, request, user));
    }

    @GetMapping("/pos/payment-options")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Obtener métodos de pago habilitados y requisitos para la caja POS según sucursal")
    public ResponseEntity<List<PaymentDtos.PosPaymentOptionResponse>> getPosOptions(
            @RequestParam(required = false) UUID branchId) {
        UUID branchScope = securityService.resolveBranchScope(branchId);
        return ResponseEntity.ok(service.getPosPaymentOptions(branchScope));
    }
}
