package com.kiments.salescustomers.payments.service;

import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.payments.domain.BranchPaymentMethodSetting;
import com.kiments.salescustomers.payments.domain.PaymentMethod;
import com.kiments.salescustomers.payments.domain.PaymentMethodAccount;
import com.kiments.salescustomers.payments.domain.PaymentMethodKind;
import com.kiments.salescustomers.payments.dto.PaymentDtos;
import com.kiments.salescustomers.payments.repository.BranchPaymentMethodSettingRepository;
import com.kiments.salescustomers.payments.repository.PaymentMethodAccountRepository;
import com.kiments.salescustomers.payments.repository.PaymentMethodRepository;
import com.kiments.salescustomers.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class PaymentMethodService {

    private final PaymentMethodRepository methodRepository;
    private final PaymentMethodAccountRepository accountRepository;
    private final BranchPaymentMethodSettingRepository branchSettingRepository;
    private final AuditService auditService;

    public PaymentMethodService(PaymentMethodRepository methodRepository,
                                PaymentMethodAccountRepository accountRepository,
                                BranchPaymentMethodSettingRepository branchSettingRepository,
                                AuditService auditService) {
        this.methodRepository = methodRepository;
        this.accountRepository = accountRepository;
        this.branchSettingRepository = branchSettingRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<PaymentDtos.MethodResponse> listMethods(Boolean enabledOnly) {
        List<PaymentMethod> methods = Boolean.TRUE.equals(enabledOnly)
                ? methodRepository.findAllByEnabledTrueOrderByCreatedAtAsc()
                : methodRepository.findAllByOrderByCreatedAtAsc();
        return methods.stream().map(this::toMethodResponse).toList();
    }

    @Transactional(readOnly = true)
    public PaymentDtos.MethodResponse getMethodById(UUID id) {
        PaymentMethod method = methodRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND", "Método de pago no encontrado"));
        return toMethodResponse(method);
    }

    @Transactional
    public PaymentDtos.MethodResponse createMethod(PaymentDtos.CreateMethod request, CurrentUser currentUser) {
        String cleanCode = request.code().trim().toUpperCase();
        if (methodRepository.existsByCodeIgnoreCase(cleanCode)) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_METHOD_CODE_DUPLICATE",
                    "Ya existe un método de pago registrado con el código: " + cleanCode);
        }

        PaymentMethod method = new PaymentMethod(
                UUID.randomUUID(),
                cleanCode,
                request.name().trim(),
                request.description(),
                request.kind(),
                request.enabled() != null ? request.enabled() : true
        );

        PaymentMethod saved = methodRepository.save(method);
        auditService.log("PaymentMethod", saved.getId(), "CREATE", currentUser.userId().toString(), "Creado método: " + saved.getCode());
        return toMethodResponse(saved);
    }

    @Transactional
    public PaymentDtos.MethodResponse updateMethod(UUID id, PaymentDtos.UpdateMethod request, CurrentUser currentUser) {
        PaymentMethod method = methodRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND", "Método de pago no encontrado"));

        if (request.name() != null && !request.name().isBlank()) {
            String cleanName = request.name().trim();
            if (methodRepository.existsByNameIgnoreCaseAndIdNot(cleanName, id)) {
                throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_METHOD_NAME_DUPLICATE",
                        "Ya existe un método de pago con el nombre: " + cleanName);
            }
            method.setName(cleanName);
        }

        if (request.description() != null) {
            method.setDescription(request.description());
        }

        if (request.kind() != null) {
            method.setKind(request.kind());
        }

        PaymentMethod updated = methodRepository.save(method);
        auditService.log("PaymentMethod", updated.getId(), "UPDATE", currentUser.userId().toString(), "Actualizado método: " + updated.getCode());
        return toMethodResponse(updated);
    }

    @Transactional
    public PaymentDtos.MethodResponse changeMethodStatus(UUID id, boolean enabled, CurrentUser currentUser) {
        PaymentMethod method = methodRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND", "Método de pago no encontrado"));

        method.setEnabled(enabled);
        PaymentMethod saved = methodRepository.save(method);
        auditService.log("PaymentMethod", saved.getId(), "CHANGE_STATUS", currentUser.userId().toString(), "Estado cambiado a: " + enabled);
        return toMethodResponse(saved);
    }

    @Transactional
    public void deleteMethod(UUID id, CurrentUser currentUser) {
        PaymentMethod method = methodRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND", "Método de pago no encontrado"));

        // Se desactiva en vez de borrado físico destructivo para conservar trazabilidad
        method.setEnabled(false);
        methodRepository.save(method);
        auditService.log("PaymentMethod", method.getId(), "DELETE_SOFT", currentUser.userId().toString(), "Desactivado por eliminación lógica");
    }

    // --- Cuentas Bancarias / Billeteras ---

    @Transactional(readOnly = true)
    public List<PaymentDtos.AccountResponse> listAccounts(UUID paymentMethodId) {
        ensureMethodExists(paymentMethodId);
        return accountRepository.findByPaymentMethodIdOrderByCreatedAtAsc(paymentMethodId).stream()
                .map(this::toAccountResponse)
                .toList();
    }

    @Transactional
    public PaymentDtos.AccountResponse createAccount(UUID paymentMethodId, PaymentDtos.CreateAccount request, CurrentUser currentUser) {
        PaymentMethod method = methodRepository.findById(paymentMethodId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND", "Método de pago no encontrado"));

        PaymentMethodAccount account = new PaymentMethodAccount(
                UUID.randomUUID(),
                method,
                request.label().trim(),
                request.accountNumber().trim(),
                request.holder(),
                request.enabled() != null ? request.enabled() : true
        );

        PaymentMethodAccount saved = accountRepository.save(account);
        auditService.log("PaymentMethodAccount", saved.getId(), "CREATE", currentUser.userId().toString(),
                "Cuenta agregada a " + method.getCode() + ": " + saved.getLabel());
        return toAccountResponse(saved);
    }

    @Transactional
    public PaymentDtos.AccountResponse updateAccount(UUID paymentMethodId, UUID accountId, PaymentDtos.UpdateAccount request, CurrentUser currentUser) {
        ensureMethodExists(paymentMethodId);
        PaymentMethodAccount account = accountRepository.findByIdAndPaymentMethodId(accountId, paymentMethodId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Cuenta no encontrada para este método"));

        if (request.label() != null && !request.label().isBlank()) {
            account.setLabel(request.label().trim());
        }
        if (request.accountNumber() != null && !request.accountNumber().isBlank()) {
            account.setAccountNumber(request.accountNumber().trim());
        }
        if (request.holder() != null) {
            account.setHolder(request.holder());
        }
        if (request.enabled() != null) {
            account.setEnabled(request.enabled());
        }

        PaymentMethodAccount updated = accountRepository.save(account);
        auditService.log("PaymentMethodAccount", updated.getId(), "UPDATE", currentUser.userId().toString(), "Actualizada cuenta");
        return toAccountResponse(updated);
    }

    @Transactional
    public void deleteAccount(UUID paymentMethodId, UUID accountId, CurrentUser currentUser) {
        ensureMethodExists(paymentMethodId);
        PaymentMethodAccount account = accountRepository.findByIdAndPaymentMethodId(accountId, paymentMethodId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Cuenta no encontrada"));

        accountRepository.delete(account);
        auditService.log("PaymentMethodAccount", accountId, "DELETE", currentUser.userId().toString(), "Eliminada cuenta bancaria");
    }

    // --- Configuración por Sucursal ---

    @Transactional(readOnly = true)
    public List<PaymentDtos.BranchRuleResponse> getBranchSettings(UUID branchId) {
        List<BranchPaymentMethodSetting> settings = branchSettingRepository.findByBranchId(branchId);
        List<PaymentMethod> allMethods = methodRepository.findAllByOrderByCreatedAtAsc();

        Map<UUID, BranchPaymentMethodSetting> settingMap = new HashMap<>();
        for (BranchPaymentMethodSetting s : settings) {
            settingMap.put(s.getPaymentMethod().getId(), s);
        }

        List<PaymentDtos.BranchRuleResponse> responses = new ArrayList<>();
        for (PaymentMethod m : allMethods) {
            BranchPaymentMethodSetting setting = settingMap.get(m.getId());
            if (setting != null) {
                responses.add(new PaymentDtos.BranchRuleResponse(
                        setting.getId(),
                        branchId,
                        m.getId(),
                        m.getCode(),
                        m.getName(),
                        setting.isEnabled(),
                        setting.isRequireOperationCode(),
                        setting.isRequireOperationDate(),
                        setting.isRequireOperationTime()
                ));
            } else {
                responses.add(new PaymentDtos.BranchRuleResponse(
                        null,
                        branchId,
                        m.getId(),
                        m.getCode(),
                        m.getName(),
                        m.isEnabled(),
                        false,
                        false,
                        false
                ));
            }
        }
        return responses;
    }

    @Transactional
    public List<PaymentDtos.BranchRuleResponse> updateBranchSettings(UUID branchId, PaymentDtos.UpdateBranchRulesRequest request, CurrentUser currentUser) {
        for (PaymentDtos.BranchRuleDto rule : request.rules()) {
            PaymentMethod method = methodRepository.findById(rule.paymentMethodId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND",
                            "Método de pago no encontrado: " + rule.paymentMethodId()));

            Optional<BranchPaymentMethodSetting> existingOpt = branchSettingRepository.findByBranchIdAndPaymentMethodId(branchId, method.getId());
            if (existingOpt.isPresent()) {
                BranchPaymentMethodSetting s = existingOpt.get();
                s.setEnabled(rule.enabled());
                s.setRequireOperationCode(rule.requireOperationCode());
                s.setRequireOperationDate(rule.requireOperationDate());
                s.setRequireOperationTime(rule.requireOperationTime());
                branchSettingRepository.save(s);
            } else {
                BranchPaymentMethodSetting s = new BranchPaymentMethodSetting(
                        UUID.randomUUID(),
                        branchId,
                        method,
                        rule.enabled(),
                        rule.requireOperationCode(),
                        rule.requireOperationDate(),
                        rule.requireOperationTime()
                );
                branchSettingRepository.save(s);
            }
        }

        auditService.log("BranchPaymentMethodSetting", branchId, "UPDATE_SETTINGS", currentUser.userId().toString(),
                "Actualizadas reglas de pago para sucursal " + branchId);

        return getBranchSettings(branchId);
    }

    @Transactional(readOnly = true)
    public List<PaymentDtos.PosPaymentOptionResponse> getPosPaymentOptions(UUID branchId) {
        List<PaymentMethod> methods = methodRepository.findAllByEnabledTrueOrderByCreatedAtAsc();
        List<BranchPaymentMethodSetting> branchSettings = (branchId != null)
                ? branchSettingRepository.findByBranchId(branchId)
                : Collections.emptyList();

        Map<UUID, BranchPaymentMethodSetting> ruleMap = new HashMap<>();
        for (BranchPaymentMethodSetting bs : branchSettings) {
            ruleMap.put(bs.getPaymentMethod().getId(), bs);
        }

        List<PaymentDtos.PosPaymentOptionResponse> options = new ArrayList<>();
        for (PaymentMethod m : methods) {
            BranchPaymentMethodSetting rule = ruleMap.get(m.getId());
            boolean enabledInBranch = (rule == null) || rule.isEnabled();

            if (!enabledInBranch) {
                continue; // Si la sucursal desactivó este método, no se ofrece en el POS
            }

            boolean reqOpCode = rule != null && rule.isRequireOperationCode();
            boolean reqOpDate = rule != null && rule.isRequireOperationDate();
            boolean reqOpTime = rule != null && rule.isRequireOperationTime();

            List<PaymentDtos.AccountResponse> activeAccounts = accountRepository.findByPaymentMethodIdAndEnabledTrue(m.getId())
                    .stream()
                    .map(this::toAccountResponse)
                    .toList();

            options.add(new PaymentDtos.PosPaymentOptionResponse(
                    m.getId(),
                    m.getCode(),
                    m.getName(),
                    m.getKind(),
                    true,
                    reqOpCode,
                    reqOpDate,
                    reqOpTime,
                    activeAccounts
            ));
        }
        return options;
    }

    private void ensureMethodExists(UUID id) {
        if (!methodRepository.existsById(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND", "Método de pago no encontrado");
        }
    }

    private PaymentDtos.MethodResponse toMethodResponse(PaymentMethod method) {
        List<PaymentDtos.AccountResponse> accounts = accountRepository.findByPaymentMethodIdOrderByCreatedAtAsc(method.getId())
                .stream()
                .map(this::toAccountResponse)
                .toList();

        return new PaymentDtos.MethodResponse(
                method.getId(),
                method.getCode(),
                method.getName(),
                method.getDescription(),
                method.getKind(),
                method.isEnabled(),
                accounts,
                method.getCreatedAt(),
                method.getUpdatedAt(),
                method.getVersion()
        );
    }

    private PaymentDtos.AccountResponse toAccountResponse(PaymentMethodAccount account) {
        return new PaymentDtos.AccountResponse(
                account.getId(),
                account.getPaymentMethod().getId(),
                account.getLabel(),
                account.getAccountNumber(),
                account.getHolder(),
                account.isEnabled()
        );
    }
}
