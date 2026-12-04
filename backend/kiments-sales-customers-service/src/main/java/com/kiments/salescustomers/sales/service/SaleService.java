package com.kiments.salescustomers.sales.service;

import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.DocumentType;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.idempotency.IdempotencyRecord;
import com.kiments.salescustomers.idempotency.IdempotencyService;
import com.kiments.salescustomers.numbering.domain.SeriesDocumentType;
import com.kiments.salescustomers.numbering.service.NumberingService;
import com.kiments.salescustomers.payments.domain.BranchPaymentMethodSetting;
import com.kiments.salescustomers.payments.domain.PaymentMethod;
import com.kiments.salescustomers.payments.domain.PaymentMethodKind;
import com.kiments.salescustomers.payments.repository.BranchPaymentMethodSettingRepository;
import com.kiments.salescustomers.payments.repository.PaymentMethodRepository;
import com.kiments.salescustomers.ports.auth.AuthClientPort;
import com.kiments.salescustomers.ports.auth.AuthSnapshotResolver;
import com.kiments.salescustomers.ports.billing.BillingClientPort;
import com.kiments.salescustomers.ports.inventory.InventoryClientPort;
import com.kiments.salescustomers.sales.domain.*;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.sales.repository.*;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.security.CurrentUser;
import com.kiments.salescustomers.shared.MoneyUtils;
import com.kiments.salescustomers.shared.PageResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class SaleService {

    private static final Logger log = LoggerFactory.getLogger(SaleService.class);

    private final SaleRepository saleRepository;
    private final SaleItemRepository itemRepository;
    private final SalePaymentRepository paymentRepository;
    private final SalePaymentCorrectionRepository paymentCorrectionRepository;
    private final SaleOperationRepository operationRepository;
    private final CustomerRepository customerRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final BranchPaymentMethodSettingRepository branchPaymentSettingRepository;
    private final SaleCalculationService calculationService;
    private final NumberingService numberingService;
    private final InventoryClientPort inventoryClient;
    @org.springframework.beans.factory.annotation.Autowired private FiscalConversionService fiscalIntegration;
    private final BillingClientPort billingClient;
    private final AuthClientPort authClient;
    private final BranchSecurityService securityService;
    private final IdempotencyService idempotencyService;
    private final AuditService auditService;
    private final SaleConfirmationTxService confirmationTxService;

    public SaleService(SaleRepository saleRepository,
                       SaleItemRepository itemRepository,
                       SalePaymentRepository paymentRepository,
                       SalePaymentCorrectionRepository paymentCorrectionRepository,
                       SaleOperationRepository operationRepository,
                       CustomerRepository customerRepository,
                       PaymentMethodRepository paymentMethodRepository,
                       BranchPaymentMethodSettingRepository branchPaymentSettingRepository,
                       SaleCalculationService calculationService,
                       NumberingService numberingService,
                       InventoryClientPort inventoryClient,
                       BillingClientPort billingClient,
                       AuthClientPort authClient,
                       BranchSecurityService securityService,
                       IdempotencyService idempotencyService,
                       AuditService auditService,
                       SaleConfirmationTxService confirmationTxService) {
        this.saleRepository = saleRepository;
        this.itemRepository = itemRepository;
        this.paymentRepository = paymentRepository;
        this.paymentCorrectionRepository = paymentCorrectionRepository;
        this.operationRepository = operationRepository;
        this.customerRepository = customerRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.branchPaymentSettingRepository = branchPaymentSettingRepository;
        this.calculationService = calculationService;
        this.numberingService = numberingService;
        this.inventoryClient = inventoryClient;
        this.billingClient = billingClient;
        this.authClient = authClient;
        this.securityService = securityService;
        this.idempotencyService = idempotencyService;
        this.auditService = auditService;
        this.confirmationTxService = confirmationTxService;
    }

    // --- 1. PREVIEW DE VENTA ---

    @Transactional(readOnly = true)
    public SaleDtos.PreviewResponse preview(SaleDtos.PreviewSaleRequest request, CurrentUser currentUser, String bearerToken) {
        UUID branchScope = securityService.resolveBranchScope(request.branchId());
        var calc = calculationService.calculateSale(
                request.items(),
                request.discountType(),
                request.discountValue(),
                branchScope,
                bearerToken
        );

        List<SaleDtos.PreviewLineResponse> lines = calc.lines().stream().map(l -> new SaleDtos.PreviewLineResponse(
                l.variant().id(),
                l.variant().productName(),
                l.variant().sku(),
                l.variant().colorName(),
                l.variant().sizeName(),
                l.quantity(),
                l.unitPrice(),
                l.priceType(),
                l.lineSubtotal(),
                l.lineDiscount(),
                l.lineTotal()
        )).toList();

        return new SaleDtos.PreviewResponse(
                calc.subtotal(),
                calc.discountType(),
                calc.discountValue(),
                calc.discountAmount(),
                calc.total(),
                lines
        );
    }

    // --- 2. CREAR BORRADOR PERSISTENTE (DRAFT) ---

    @Transactional
    public SaleDtos.SaleResponse createDraft(SaleDtos.CreateSale request, CurrentUser currentUser, String bearerToken) {
        UUID branchId = securityService.resolveBranchScope(request.branchId());

        // Validar sucursal en Auth (siempre que el usuario tenga acceso de lectura)
        String branchName = AuthSnapshotResolver.resolveBranchName(authClient, securityService, branchId, bearerToken, true);

        // Resolver y validar cliente
        Customer customer;
        if (request.customerId() != null) {
            customer = customerRepository.findByIdAndDeletedAtIsNull(request.customerId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Cliente no encontrado"));
            if (!customer.isEnabled()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CUSTOMER_DISABLED", "El cliente seleccionado se encuentra desactivado");
            }
        } else {
            customer = customerRepository.findByGenericTrueAndDeletedAtIsNull()
                    .orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "GENERIC_CUSTOMER_MISSING",
                            "Cliente genérico no inicializado en la base de datos"));
        }

        // Validar reglas del cliente según el tipo de comprobante solicitado
        validateCustomerForDocument(customer, request.documentType());

        // Calcular importes y líneas
        var calc = calculationService.calculateSale(
                request.items(),
                request.discountType(),
                request.discountValue(),
                branchId,
                bearerToken
        );

        // Generar número de orden único y secuencia corta global desde secuencia PostgreSQL
        String orderNumber = generateOrderNumber();
        Long orderSequence = saleRepository.nextOrderSequence();
        String sellerName = AuthSnapshotResolver.resolveSellerName(authClient, currentUser, bearerToken);

        Sale sale = new Sale(
                UUID.randomUUID(),
                orderNumber,
                orderSequence,
                request.documentType(),
                branchId,
                branchName,
                currentUser.userId(),
                sellerName,
                customer,
                customer.getName(),
                customer.getDocumentType().name(),
                customer.getDocumentNumber(),
                customer.getAddress(),
                customer.getPhone(),
                customer.getEmail(),
                calc.subtotal(),
                calc.discountType(),
                calc.discountValue(),
                calc.discountAmount(),
                calc.total(),
                request.observations(),
                request.quotationId()
        );

        if (request.seriesCode() != null && !request.seriesCode().isBlank()) {
            sale.setSeriesCode(request.seriesCode().trim().toUpperCase());
        }

        // Crear líneas de venta
        for (int i = 0; i < calc.lines().size(); i++) {
            var l = calc.lines().get(i);
            SaleItem item = new SaleItem(
                    UUID.randomUUID(),
                    sale,
                    i + 1,
                    l.variant().productId(),
                    l.variant().id(),
                    l.variant().productName(),
                    l.variant().sku(),
                    l.variant().colorName(),
                    l.variant().sizeName(),
                    l.quantity(),
                    l.priceType(),
                    l.unitPrice(),
                    l.lineSubtotal(),
                    l.lineDiscount(),
                    l.lineTotal()
            );
            sale.getItems().add(item);
        }

        // Validar y registrar pagos si fueron enviados
        if (request.payments() != null && !request.payments().isEmpty()) {
            validateAndAttachPayments(sale, request.payments(), branchId);
        }

        Sale saved = saleRepository.save(sale);
        auditService.log("Sale", saved.getId(), "CREATE_DRAFT", currentUser.userId().toString(),
                "Creado borrador de venta orden " + saved.getOrderNumber() + " total=" + saved.getTotal());

        return toSaleResponse(saved);
    }

    // --- 3. CONFIRMACIÓN IDEMPOTENTE Y DISTRIBUIDA (CONFIRM) ---

    public SaleDtos.SaleResponse confirm(UUID saleId, String idempotencyKey, CurrentUser currentUser, String bearerToken) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_IDEMPOTENCY_KEY",
                    "La cabecera 'Idempotency-Key' es obligatoria para la confirmación de la venta");
        }

        // 1. Verificar idempotencia
        String reqHash = idempotencyService.computeHash(saleId.toString());
        Optional<IdempotencyRecord> existingRecord = idempotencyService.find(idempotencyKey);
        idempotencyService.validateNotConflicting(existingRecord, reqHash);

        if (existingRecord.isPresent()) {
            log.info("Confirmación idempotente detectada para key {}. Retornando resultado previo.", idempotencyKey);
            return confirmationTxService.getSaleResponse(saleId);
        }

        // 2. Transacción Local 1 (Efectiva a través de proxy Spring): Validaciones previas y transición a CONFIRMING
        SalePreparationData prep = confirmationTxService.prepareForConfirmation(saleId, currentUser);

        // 3. Llamada HTTP a Inventario FUERA de la transacción local
        InventoryClientPort.SaleStockDeductionResponse deductResponse = null;
        if (prep.inventoryStatus() != InventoryStatus.DEDUCTED) {
            // Verificar si Inventario ya procesó la deducción previamente (recuperación ante timeout o reintento)
            InventoryClientPort.InventoryOperationStatus opStatus = inventoryClient.getOperationStatus(prep.saleId(), bearerToken);
            if (opStatus != null && "DEDUCTED".equalsIgnoreCase(opStatus.status())) {
                log.info("Inventario ya tiene registrada la deducción de stock para saleId {}", prep.saleId());
            } else {
                InventoryClientPort.SaleStockDeductionRequest deductRequest = new InventoryClientPort.SaleStockDeductionRequest(
                        prep.saleId(),
                        prep.branchId(),
                        prep.orderNumber(),
                        "Venta POS orden " + prep.orderNumber(),
                        prep.stockItems()
                );
                try {
                    deductResponse = inventoryClient.deductStock(deductRequest, idempotencyKey, bearerToken);
                } catch (ApiException ex) {
                    confirmationTxService.recordOperationFailure(prep.saleId(), SaleOperationType.INVENTORY_DEDUCT, "MS-02", idempotencyKey, ex.getMessage());
                    throw ex;
                } catch (Exception ex) {
                    confirmationTxService.recordOperationFailure(prep.saleId(), SaleOperationType.INVENTORY_DEDUCT, "MS-02", idempotencyKey, ex.getMessage());
                    throw ex;
                }
            }
        }

        // 4. Transacción Local 2 (Efectiva a través de proxy Spring): Confirmar venta, asignar correlativo y registrar operación
        SaleDtos.SaleResponse response = confirmationTxService.finalizeConfirmation(prep.saleId(), deductResponse, idempotencyKey, currentUser);

        if(prep.documentType()!=SaleDocumentType.NOTA_DE_VENTA){
            try{fiscalIntegration.issueConfirmed(saleId,bearerToken!=null&&bearerToken.startsWith("Bearer ")?bearerToken:"Bearer "+bearerToken);}
            catch(RuntimeException ex){log.warn("Venta {} confirmada; emisión fiscal pendiente",saleId);}
            response=confirmationTxService.getSaleResponse(saleId);
        }
        idempotencyService.record(idempotencyKey, "Sale", response.id().toString(), reqHash, 200, response);
        return response;
    }

    // --- 4. ANULACIÓN DE VENTA (CANCEL) ---

    @Transactional
    public SaleDtos.SaleResponse cancel(UUID saleId, SaleDtos.CancelSaleRequest request, String idempotencyKey,
                                        CurrentUser currentUser, String bearerToken) {
        Sale sale = saleRepository.findWithItemsById(saleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SALE_NOT_FOUND", "Venta no encontrada"));

        securityService.enforceSaleAccess(sale);
        sale.getPayments().forEach(p -> {
            if (p.getPaymentMethod() != null) p.getPaymentMethod().getId();
        });

        if (sale.getCommercialStatus() == CommercialStatus.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "SALE_ALREADY_CANCELLED", "La venta ya se encuentra anulada");
        }

        if(sale.getCommercialStatus()==CommercialStatus.CONFIRMED && sale.getFiscalStatus()!=FiscalStatus.NOT_APPLICABLE){
            throw new ApiException(HttpStatus.CONFLICT,"FISCAL_CANCELLATION_REQUIRED","La venta tiene emisión fiscal vinculada o pendiente. Requiere el procedimiento fiscal correspondiente antes de una anulación comercial.");
        }

        // Si ya fue descontado el stock en Inventario, se debe devolver
        if (sale.getInventoryStatus() == InventoryStatus.DEDUCTED) {
            List<InventoryClientPort.SaleStockItem> returnItems = sale.getItems().stream()
                    .map(i -> new InventoryClientPort.SaleStockItem(i.getVariantId(), i.getQuantity()))
                    .toList();

            InventoryClientPort.SaleStockReturnRequest returnReq = new InventoryClientPort.SaleStockReturnRequest(
                    sale.getId(),
                    sale.getBranchId(),
                    sale.getDocumentNumber() != null ? sale.getDocumentNumber() : sale.getOrderNumber(),
                    request.reason(),
                    returnItems
            );

            try {
                inventoryClient.returnStock(returnReq, idempotencyKey != null ? idempotencyKey : UUID.randomUUID().toString(), bearerToken);
                sale.setInventoryStatus(InventoryStatus.RETURNED);
            } catch (Exception e) {
                log.error("Fallo al devolver stock de la venta {}: {}", saleId, e.getMessage());
                // No se marca CANCELLED si la reversión física no fue exitosa
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_REVERSION_FAILED",
                        "No se pudo completar la devolución de mercadería en Inventario: " + e.getMessage() + ". La venta no ha sido anulada.");
            }
        }

        sale.setCommercialStatus(CommercialStatus.CANCELLED);
        if (sale.getInternalDocumentStatus() == InternalDocumentStatus.EMITTED) {
            sale.setInternalDocumentStatus(InternalDocumentStatus.ANNULLED);
        }
        sale.setCancelReason(request.reason().trim());
        sale.setCancelledAt(Instant.now());
        sale.setCancelledBy(currentUser.userId().toString());

        Sale saved = saleRepository.save(sale);
        auditService.log("Sale", saved.getId(), "CANCEL", currentUser.userId().toString(), "Venta anulada. Motivo=" + request.reason());
        return toSaleResponse(saved);
    }

    // --- 5. CONSULTAS Y LISTADOS ---

    @Transactional(readOnly = true)
    public PageResponse<SaleDtos.SaleResponse> list(
            String query,
            String orderNumber,
            UUID customerId,
            UUID sellerId,
            UUID branchId,
            SaleDocumentType documentType,
            CommercialStatus status,
            Instant from,
            Instant to,
            int page,
            int size
    ) {
        return list(query, orderNumber, null, customerId, sellerId, branchId, documentType, status, from, to, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<SaleDtos.SaleResponse> list(
            String query,
            String orderNumber,
            Long orderSequence,
            UUID customerId,
            UUID sellerId,
            UUID branchId,
            SaleDocumentType documentType,
            CommercialStatus status,
            Instant from,
            Instant to,
            int page,
            int size
    ) {
        UUID branchScope = securityService.resolveBranchScope(branchId);
        int validatedPage = Math.max(0, page);
        int validatedSize = Math.clamp(size, 1, 100);
        Pageable pageable = PageRequest.of(
                validatedPage,
                validatedSize,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))
        );

        Specification<Sale> spec = SaleSpecifications.filterHistory(
                query, orderNumber, orderSequence, customerId, securityService.resolveSellerScope(sellerId), branchScope, documentType, status, from, to
        );

        Page<Sale> salesPage = saleRepository.findAll(spec, pageable);
        return PageResponse.from(salesPage.map(s -> {
            s.getPayments().forEach(p -> {
                if (p.getPaymentMethod() != null) p.getPaymentMethod().getId();
            });
            return confirmationTxService.toSaleResponse(s);
        }));
    }

    @Transactional(readOnly = true)
    public SaleDtos.SaleResponse getById(UUID id) {
        Sale sale = saleRepository.findWithItemsById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SALE_NOT_FOUND", "Venta no encontrada"));
        securityService.enforceSaleAccess(sale);
        sale.getPayments().forEach(p -> {
            if (p.getPaymentMethod() != null) p.getPaymentMethod().getId();
        });
        return confirmationTxService.toSaleResponse(sale);
    }

    @Transactional(readOnly = true)
    public SaleDtos.OperationStatusResponse getOperationStatus(UUID saleId) {
        Sale sale = saleRepository.findById(saleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SALE_NOT_FOUND", "Venta no encontrada"));
        securityService.enforceSaleAccess(sale);

        List<SaleDtos.OperationLogResponse> ops = operationRepository.findBySaleIdOrderByCreatedAtAsc(saleId).stream()
                .map(o -> new SaleDtos.OperationLogResponse(
                        o.getId(),
                        o.getOperationType(),
                        o.getTargetService(),
                        o.getIdempotencyKey(),
                        o.getStatus(),
                        o.getErrorMessage(),
                        o.getRetryCount(),
                        o.getCreatedAt()
                )).toList();

        return new SaleDtos.OperationStatusResponse(
                sale.getId(),
                sale.getOrderNumber(),
                sale.getOrderSequence(),
                sale.getCommercialStatus(),
                sale.getInventoryStatus(),
                sale.getFiscalStatus(),
                ops
        );
    }

    @Transactional(readOnly = true)
    public List<SaleDtos.SalePaymentResponse> getPayments(UUID saleId) {
        Sale sale = saleRepository.findById(saleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SALE_NOT_FOUND", "Venta no encontrada"));
        securityService.enforceSaleAccess(sale);

        return paymentRepository.findBySaleIdOrderByCreatedAtAsc(saleId).stream()
                .map(confirmationTxService::toPaymentResponse)
                .toList();
    }

    // --- 6. CORRECCIÓN AUDITADA DE PAGO ---

    @Transactional
    public SaleDtos.SalePaymentResponse correctPayment(UUID saleId, UUID paymentId, SaleDtos.PaymentCorrectionRequest request, CurrentUser currentUser) {
        Sale sale = saleRepository.findById(saleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SALE_NOT_FOUND", "Venta no encontrada"));
        securityService.enforceSaleAccess(sale);

        SalePayment payment = paymentRepository.findByIdAndSaleId(paymentId, saleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Pago no encontrado en esta venta"));

        PaymentMethod newMethod = paymentMethodRepository.findById(request.newPaymentMethodId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND", "Nuevo método de pago no encontrado"));

        if (!newMethod.isEnabled()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_METHOD_DISABLED", "El método de pago seleccionado está desactivado");
        }

        BigDecimal oldAmount = payment.getAmountApplied();
        String oldMethodCode = payment.getPaymentMethodCodeSnapshot();
        String oldOpCode = payment.getOperationCode();

        payment.setPaymentMethod(newMethod);
        payment.setAmountApplied(request.newAmount());
        if (request.newOperationCode() != null) {
            payment.setOperationCode(request.newOperationCode().trim());
        }

        // Auditar corrección en la tabla dedicada
        SalePaymentCorrection correction = new SalePaymentCorrection(
                UUID.randomUUID(),
                sale,
                payment,
                request.reason().trim(),
                oldMethodCode,
                newMethod.getCode(),
                oldAmount,
                request.newAmount(),
                oldOpCode,
                request.newOperationCode(),
                currentUser.userId().toString()
        );
        paymentCorrectionRepository.save(correction);

        auditService.log("SalePayment", payment.getId(), "PAYMENT_CORRECTION", currentUser.userId().toString(),
                "Pago corregido de " + oldMethodCode + " (S/ " + oldAmount + ") a " + newMethod.getCode() + " (S/ " + request.newAmount() + "). Motivo=" + request.reason());

        return confirmationTxService.toPaymentResponse(paymentRepository.save(payment));
    }

    // --- Validaciones Internas ---

    private void validateCustomerForDocument(Customer customer, SaleDocumentType docType) {
        if (docType == SaleDocumentType.NOTA_DE_VENTA) {
            return; // NOTA admite cliente genérico o identificado
        }

        if (customer.isGeneric()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CUSTOMER_REQUIRED_FOR_FISCAL",
                    "Para emitir comprobantes de tipo " + docType + " se requiere un cliente debidamente identificado.");
        }

        if (docType == SaleDocumentType.FACTURA) {
            if (customer.getDocumentType() != DocumentType.RUC) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "RUC_REQUIRED_FOR_FACTURA",
                        "Para emitir FACTURA el cliente debe contar obligatoriamente con RUC.");
            }
            if (customer.getAddress() == null || customer.getAddress().isBlank()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ADDRESS_REQUIRED_FOR_FACTURA",
                        "Para emitir FACTURA la dirección fiscal del cliente es obligatoria.");
            }
        }
    }

    private void validateAndAttachPayments(Sale sale, List<SaleDtos.CreateSalePayment> payments, UUID branchId) {
        BigDecimal sumApplied = BigDecimal.ZERO;

        for (SaleDtos.CreateSalePayment p : payments) {
            PaymentMethod method = paymentMethodRepository.findById(p.paymentMethodId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND",
                            "Método de pago no encontrado: " + p.paymentMethodId()));

            if (!method.isEnabled()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_METHOD_DISABLED",
                        "El método de pago '" + method.getName() + "' se encuentra desactivado");
            }

            // Validar requisitos configurados por sucursal
            Optional<BranchPaymentMethodSetting> settingOpt = branchPaymentSettingRepository.findByBranchIdAndPaymentMethodId(branchId, method.getId());
            if (settingOpt.isPresent()) {
                BranchPaymentMethodSetting setting = settingOpt.get();
                if (!setting.isEnabled()) {
                    throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_METHOD_DISABLED_IN_BRANCH",
                            "El método de pago '" + method.getName() + "' no está habilitado en esta sucursal");
                }
                if (setting.isRequireOperationCode() && (p.operationCode() == null || p.operationCode().isBlank())) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "OPERATION_CODE_REQUIRED",
                            "El método '" + method.getName() + "' requiere el código o número de operación");
                }
                if (setting.isRequireOperationDate() && p.operationDate() == null) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "OPERATION_DATE_REQUIRED",
                            "El método '" + method.getName() + "' requiere la fecha de la operación");
                }
                if (setting.isRequireOperationTime() && p.operationTime() == null) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "OPERATION_TIME_REQUIRED",
                            "El método '" + method.getName() + "' requiere la hora de la operación");
                }
            }

            BigDecimal applied = MoneyUtils.scale(p.amountApplied());
            sumApplied = sumApplied.add(applied);

            SalePayment payment = new SalePayment(
                    UUID.randomUUID(),
                    sale,
                    method,
                    method.getCode(),
                    method.getName(),
                    method.getKind().name(),
                    null,
                    applied,
                    p.cashReceived() != null ? MoneyUtils.scale(p.cashReceived()) : null,
                    p.changeGiven() != null ? MoneyUtils.scale(p.changeGiven()) : null,
                    p.operationCode() != null ? p.operationCode().trim() : null,
                    p.operationDate(),
                    p.operationTime()
            );
            sale.getPayments().add(payment);
        }

        if (sumApplied.compareTo(sale.getTotal()) != 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_AMOUNT_MISMATCH",
                    "El total aplicado en los pagos (S/ " + sumApplied + ") debe coincidir exactamente con el total de la venta (S/ " + sale.getTotal() + ")");
        }
    }

    private String generateOrderNumber() {
        String dateStr = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        int rand = ThreadLocalRandom.current().nextInt(100000, 999999);
        return "ORD-" + dateStr + "-" + rand;
    }

    public SaleDtos.SaleResponse toSaleResponse(Sale sale) {
        return confirmationTxService.toSaleResponse(sale);
    }
}
