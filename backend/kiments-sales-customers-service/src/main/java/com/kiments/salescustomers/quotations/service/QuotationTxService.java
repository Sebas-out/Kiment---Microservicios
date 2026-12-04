package com.kiments.salescustomers.quotations.service;

import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.quotations.domain.Quotation;
import com.kiments.salescustomers.quotations.domain.QuotationItem;
import com.kiments.salescustomers.quotations.domain.QuotationStatus;
import com.kiments.salescustomers.quotations.dto.QuotationDtos;
import com.kiments.salescustomers.quotations.repository.QuotationRepository;
import com.kiments.salescustomers.sales.domain.CommercialStatus;
import com.kiments.salescustomers.sales.domain.DiscountType;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.sales.service.SaleService;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.security.CurrentUser;
import com.kiments.salescustomers.shared.MoneyUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Componente transaccional desacoplado para operaciones atómicas de cotizaciones.
 * Garantiza límites transaccionales breves sin mantener bloqueos durante llamadas HTTP.
 */
@Service
public class QuotationTxService {

    private static final Logger log = LoggerFactory.getLogger(QuotationTxService.class);

    private final QuotationRepository quotationRepository;
    private final CustomerRepository customerRepository;
    private final SaleRepository saleRepository;
    private final SaleService saleService;
    private final BranchSecurityService securityService;
    private final AuditService auditService;

    public QuotationTxService(QuotationRepository quotationRepository,
                              CustomerRepository customerRepository,
                              SaleRepository saleRepository,
                              SaleService saleService,
                              BranchSecurityService securityService,
                              AuditService auditService) {
        this.quotationRepository = quotationRepository;
        this.customerRepository = customerRepository;
        this.saleRepository = saleRepository;
        this.saleService = saleService;
        this.securityService = securityService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public QuotationMapper.UpdatePrep loadForUpdate(UUID id, QuotationDtos.UpdateQuotation request) {
        Quotation quotation = quotationRepository.findWithItemsById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "QUOTATION_NOT_FOUND", "Cotización no encontrada"));

        securityService.enforceBranchAccess(quotation.getBranchId());
        if (request.branchId() != null) {
            securityService.resolveBranchScope(request.branchId());
        }

        ensureEditableAndNotConverting(quotation, id);
        validateExpectedVersion(request.version(), quotation.getVersion());

        if (request.customerId() != null) {
            resolveAndValidateCustomer(request.customerId());
        }

        List<QuotationDtos.CreateItem> currentItems = quotation.getItems().stream()
                .map(i -> new QuotationDtos.CreateItem(
                        i.getVariantId(),
                        i.getQuantity(),
                        i.getPriceType(),
                        i.getImageUrlSnapshot()
                ))
                .toList();

        return new QuotationMapper.UpdatePrep(
                quotation.getId(),
                quotation.getBranchId(),
                quotation.getVersion(),
                quotation.getSubtotal(),
                quotation.getDiscountAmount(),
                currentItems
        );
    }

    @Transactional
    public QuotationDtos.QuotationResponse applyUpdate(
            UUID id,
            QuotationDtos.UpdateQuotation request,
            QuotationMapper.UpdatePrep prep,
            boolean branchChanged,
            UUID targetBranchId,
            String resolvedBranchName,
            QuotationMapper.CalculationResult recalculated,
            CurrentUser currentUser
    ) {
        Quotation quotation = quotationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "QUOTATION_NOT_FOUND", "Cotización no encontrada"));

        securityService.enforceBranchAccess(quotation.getBranchId());
        if (request.branchId() != null) {
            securityService.resolveBranchScope(request.branchId());
        }

        ensureEditableAndNotConverting(quotation, id);

        Long expectedVersion = request.version() != null ? request.version() : prep.originalVersion();
        validateExpectedVersion(expectedVersion, quotation.getVersion());

        if (request.customerId() != null) {
            Customer customer = resolveAndValidateCustomer(request.customerId());
            quotation.assignCustomer(customer);
        }

        if (branchChanged) {
            quotation.assignBranch(targetBranchId, resolvedBranchName);
        }

        if (recalculated != null) {
            quotation.getItems().clear();
            quotationRepository.saveAndFlush(quotation);

            for (int i = 0; i < recalculated.lines().size(); i++) {
                QuotationMapper.CalculatedLine ld = recalculated.lines().get(i);
                QuotationItem qi = new QuotationItem(
                        UUID.randomUUID(),
                        quotation,
                        i + 1,
                        ld.variant().productId(),
                        ld.variant().id(),
                        ld.variant().productName(),
                        ld.variant().sku(),
                        ld.variant().colorName(),
                        ld.variant().sizeName(),
                        ld.imageUrl(),
                        ld.quantity(),
                        ld.priceType(),
                        ld.unitPrice(),
                        ld.lineSubtotal()
                );
                quotation.getItems().add(qi);
            }
        }

        BigDecimal targetSubtotal = recalculated != null ? recalculated.subtotal() : quotation.getSubtotal();
        BigDecimal targetDiscount = request.discountAmount() != null
                ? MoneyUtils.scale(request.discountAmount())
                : quotation.getDiscountAmount();

        if (targetDiscount.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_AMOUNT", "El descuento no puede ser negativo");
        }
        if (targetDiscount.compareTo(targetSubtotal) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_AMOUNT",
                    "El descuento (" + targetDiscount + ") no puede superar el subtotal (" + targetSubtotal + ")");
        }

        if (recalculated != null || request.discountAmount() != null) {
            quotation.updateTotals(targetSubtotal, targetDiscount, targetSubtotal.subtract(targetDiscount));
        }

        if (request.observations() != null) {
            String trimmed = request.observations().trim();
            quotation.setObservations(trimmed.isEmpty() ? null : trimmed);
        }

        quotation.touchUpdatedAt();
        Quotation saved = quotationRepository.saveAndFlush(quotation);

        auditService.log("Quotation", saved.getId(), "UPDATE", currentUser.userId().toString(),
                buildAuditSummary(request, branchChanged, recalculated != null, saved));

        return QuotationMapper.toResponse(saved);
    }

    @Transactional
    public SaleDtos.SaleResponse createSaleDraftFromQuotation(
            UUID quotationId,
            QuotationDtos.ConvertQuotationRequest request,
            CurrentUser currentUser,
            String bearerToken
    ) {
        Quotation quotation = quotationRepository.findByIdForUpdate(quotationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "QUOTATION_NOT_FOUND", "Cotización no encontrada"));

        securityService.enforceBranchAccess(quotation.getBranchId());

        if (quotation.getStatus() != QuotationStatus.ACTIVE) {
            throw new ApiException(HttpStatus.CONFLICT, "QUOTATION_NOT_ACTIVE",
                    "La cotización ya fue convertida o no se encuentra en estado ACTIVA");
        }

        // Recheck under the quotation row lock: competing requests reuse one draft.
        var existing=saleRepository.findFirstByQuotationId(quotationId);
        if(existing.isPresent()) return saleService.getById(existing.get().getId());

        List<SaleDtos.CreateSaleItem> items = quotation.getItems().stream().map(qi -> new SaleDtos.CreateSaleItem(
                qi.getVariantId(),
                qi.getQuantity(),
                qi.getPriceType()
        )).toList();

        SaleDtos.CreateSale createSaleRequest = new SaleDtos.CreateSale(
                quotation.getBranchId(),
                quotation.getCustomer().getId(),
                request.documentType(),
                request.seriesCode(),
                items,
                DiscountType.FIXED,
                quotation.getDiscountAmount(),
                request.payments(),
                request.observations() != null ? request.observations() : quotation.getObservations(),
                quotation.getId()
        );

        var draft=saleService.createDraft(createSaleRequest, currentUser, bearerToken);
        quotation.setConvertedSaleId(draft.id());
        quotationRepository.save(quotation);
        return draft;
    }

    @Transactional
    public void markQuotationConverted(UUID quotationId, UUID saleId, CurrentUser currentUser) {
        Quotation quotation = quotationRepository.findById(quotationId).orElse(null);
        if (quotation != null) {
            quotation.setStatus(QuotationStatus.CONVERTED);
            quotation.setConvertedSaleId(saleId);
            quotationRepository.save(quotation);
            auditService.log("Quotation", quotationId, "CONVERT_TO_SALE", currentUser.userId().toString(),
                    "Cotización convertida a venta exitosamente. SaleId=" + saleId);
            log.info("Cotización {} marcada como CONVERTED con saleId {}", quotationId, saleId);
        }
    }

    public Customer resolveAndValidateCustomer(UUID customerId) {
        Customer customer = customerRepository.findByIdAndDeletedAtIsNull(customerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Cliente no encontrado"));
        validateCustomerForQuotation(customer);
        return customer;
    }

    public static void validateCustomerForQuotation(Customer customer) {
        if (customer.isGeneric()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "GENERIC_CUSTOMER_NOT_ALLOWED_FOR_QUOTATION",
                    "No se permite emitir ni actualizar cotizaciones con el cliente genérico. Debe seleccionar un cliente registrado.");
        }
        if (!customer.isEnabled()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CUSTOMER_DISABLED",
                    "El cliente seleccionado se encuentra desactivado");
        }
        boolean hasContact = (customer.getDocumentNumber() != null && !customer.getDocumentNumber().isBlank())
                || (customer.getPhone() != null && !customer.getPhone().isBlank())
                || (customer.getEmail() != null && !customer.getEmail().isBlank());
        if (!hasContact) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CUSTOMER_CONTACT_REQUIRED",
                    "El cliente de la cotización debe contar con al menos un documento, teléfono o correo de contacto registrado");
        }
    }

    private void ensureEditableAndNotConverting(Quotation quotation, UUID quotationId) {
        if (quotation.getStatus() != QuotationStatus.ACTIVE) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "QUOTATION_NOT_EDITABLE",
                    "Una cotización en estado " + quotation.getStatus() + " no puede ser modificada.");
        }
        if (saleRepository.existsByQuotationIdAndCommercialStatusNot(quotationId, CommercialStatus.CANCELLED)) {
            throw new ApiException(HttpStatus.CONFLICT, "QUOTATION_CONVERSION_IN_PROGRESS",
                    "La cotización está siendo convertida a venta o ya tiene una venta vinculada y no puede editarse.");
        }
    }

    private void validateExpectedVersion(Long expectedVersion, Long currentVersion) {
        if (expectedVersion != null && !Objects.equals(expectedVersion, currentVersion)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "QUOTATION_VERSION_CONFLICT",
                    "La cotización fue modificada por otro usuario. Recargue la información antes de guardar.",
                    Map.of(
                            "expectedVersion", expectedVersion,
                            "currentVersion", currentVersion != null ? currentVersion : -1L
                    )
            );
        }
    }

    private String buildAuditSummary(QuotationDtos.UpdateQuotation request,
                                     boolean branchChanged,
                                     boolean itemsRecalculated,
                                     Quotation saved) {
        return "Cotización actualizada: " + saved.getQuotationNumber()
                + " | branchChanged=" + branchChanged
                + " | customerChanged=" + (request.customerId() != null)
                + " | itemsRecalculated=" + itemsRecalculated
                + " | total=" + saved.getTotal()
                + " | version=" + saved.getVersion();
    }
}
