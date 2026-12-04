package com.kiments.salescustomers.quotations.service;

import com.kiments.salescustomers.audit.AuditService;
import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.idempotency.IdempotencyRecord;
import com.kiments.salescustomers.idempotency.IdempotencyService;
import com.kiments.salescustomers.numbering.domain.SeriesDocumentType;
import com.kiments.salescustomers.numbering.service.NumberingService;
import com.kiments.salescustomers.ports.auth.AuthClientPort;
import com.kiments.salescustomers.ports.auth.AuthSnapshotResolver;
import com.kiments.salescustomers.ports.catalog.CatalogClientPort;
import com.kiments.salescustomers.quotations.domain.Quotation;
import com.kiments.salescustomers.quotations.domain.QuotationItem;
import com.kiments.salescustomers.quotations.domain.QuotationStatus;
import com.kiments.salescustomers.quotations.dto.QuotationDtos;
import com.kiments.salescustomers.quotations.repository.QuotationItemRepository;
import com.kiments.salescustomers.quotations.repository.QuotationRepository;
import com.kiments.salescustomers.quotations.repository.QuotationSpecifications;
import com.kiments.salescustomers.sales.domain.DiscountType;
import com.kiments.salescustomers.sales.domain.PriceType;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.sales.service.SaleConfirmationTxService;
import com.kiments.salescustomers.sales.service.SaleService;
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
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;

@Service
public class QuotationService {

    private static final Logger log = LoggerFactory.getLogger(QuotationService.class);

    private final QuotationRepository quotationRepository;
    private final QuotationItemRepository quotationItemRepository;
    private final CustomerRepository customerRepository;
    private final NumberingService numberingService;
    private final CatalogClientPort catalogClient;
    private final AuthClientPort authClient;
    private final BranchSecurityService securityService;
    private final SaleService saleService;
    private final SaleRepository saleRepository;
    private final SaleConfirmationTxService saleConfirmationTxService;
    private final QuotationTxService quotationTxService;
    private final IdempotencyService idempotencyService;
    private final AuditService auditService;

    public QuotationService(QuotationRepository quotationRepository,
                            QuotationItemRepository quotationItemRepository,
                            CustomerRepository customerRepository,
                            NumberingService numberingService,
                            CatalogClientPort catalogClient,
                            AuthClientPort authClient,
                            BranchSecurityService securityService,
                            SaleService saleService,
                            SaleRepository saleRepository,
                            SaleConfirmationTxService saleConfirmationTxService,
                            QuotationTxService quotationTxService,
                            IdempotencyService idempotencyService,
                            AuditService auditService) {
        this.quotationRepository = quotationRepository;
        this.quotationItemRepository = quotationItemRepository;
        this.customerRepository = customerRepository;
        this.numberingService = numberingService;
        this.catalogClient = catalogClient;
        this.authClient = authClient;
        this.securityService = securityService;
        this.saleService = saleService;
        this.saleRepository = saleRepository;
        this.saleConfirmationTxService = saleConfirmationTxService;
        this.quotationTxService = quotationTxService;
        this.idempotencyService = idempotencyService;
        this.auditService = auditService;
    }

    @Transactional
    public QuotationDtos.QuotationResponse create(QuotationDtos.CreateQuotation request, CurrentUser currentUser, String bearerToken) {
        UUID branchId = securityService.resolveBranchScope(request.branchId());

        Customer customer = customerRepository.findByIdAndDeletedAtIsNull(request.customerId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Cliente no encontrado"));

        QuotationTxService.validateCustomerForQuotation(customer);

        String branchName = AuthSnapshotResolver.resolveBranchName(authClient, securityService, branchId, bearerToken, false);

        // Asignar correlativo atómico de COTIZACION
        var genNum = numberingService.nextCorrelative(SeriesDocumentType.COTIZACION, request.seriesCode());

        // Consultar productos de catálogo y calcular importes (no descuenta existencias)
        QuotationMapper.CalculationResult calc = calculateLinesFromCatalog(request.items(), branchId, bearerToken);

        BigDecimal scaledSubtotal = calc.subtotal();
        BigDecimal discount = request.discountAmount() != null ? MoneyUtils.scale(request.discountAmount()) : BigDecimal.ZERO;

        if (discount.compareTo(scaledSubtotal) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_AMOUNT", "El descuento no puede superar el subtotal");
        }
        BigDecimal total = scaledSubtotal.subtract(discount);

        String sellerName = AuthSnapshotResolver.resolveSellerName(authClient, currentUser, bearerToken);
        String cleanObs = request.observations() != null && !request.observations().trim().isEmpty()
                ? request.observations().trim()
                : null;

        Quotation quotation = new Quotation(
                UUID.randomUUID(),
                genNum.fullDocumentNumber(),
                genNum.seriesCode(),
                customer,
                customer.getName(),
                customer.getDocumentType().name(),
                customer.getDocumentNumber(),
                customer.getPhone(),
                customer.getEmail(),
                customer.getAddress(),
                branchId,
                branchName,
                currentUser.userId(),
                sellerName,
                scaledSubtotal,
                discount,
                total,
                cleanObs
        );

        for (int i = 0; i < calc.lines().size(); i++) {
            QuotationMapper.CalculatedLine ld = calc.lines().get(i);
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

        Quotation saved = quotationRepository.save(quotation);
        auditService.log("Quotation", saved.getId(), "CREATE", currentUser.userId().toString(),
                "Cotización emitida: " + saved.getQuotationNumber() + " total=" + saved.getTotal());

        return QuotationMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<QuotationDtos.QuotationResponse> list(
            String query,
            QuotationStatus status,
            UUID sellerId,
            UUID branchId,
            Instant from,
            Instant to,
            int page,
            int size
    ) {
        UUID branchScope = securityService.resolveBranchScope(branchId);
        int validatedPage = Math.max(0, page);
        int validatedSize = Math.clamp(size, 1, 100);
        Pageable pageable = PageRequest.of(validatedPage, validatedSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Specification<Quotation> spec = QuotationSpecifications.filterBy(query, status, sellerId, branchScope, from, to);
        Page<Quotation> pageResult = quotationRepository.findAll(spec, pageable);
        return PageResponse.from(pageResult.map(this::conversionResponse));
    }

    @Transactional(readOnly = true)
    public QuotationDtos.QuotationResponse getById(UUID id) {
        Quotation quotation = quotationRepository.findWithItemsById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "QUOTATION_NOT_FOUND", "Cotización no encontrada"));
        securityService.enforceBranchAccess(quotation.getBranchId());
        return conversionResponse(quotation);
    }

    private QuotationDtos.QuotationResponse conversionResponse(Quotation quotation) {
        var linked=saleRepository.findFirstByQuotationId(quotation.getId()).orElse(null);
        return QuotationMapper.toResponse(quotation,linked);
    }

    public QuotationDtos.QuotationResponse update(UUID id, QuotationDtos.UpdateQuotation request, CurrentUser currentUser) {
        return update(id, request, currentUser, null);
    }

    /**
     * Actualiza una cotización ACTIVE de forma atómica e idempotente a nivel de versión:
     * - Fase 1 (Tx lectura): valida permisos, estado, no conversión en curso y versión; extrae snapshot.
     * - Fase 2 (Fuera de Tx): consulta Auth (si cambia sucursal) y Catálogo (si cambian ítems o sucursal).
     * - Fase 3 (Tx escritura atómica con bloqueo de fila): revalida versión y guarda cabecera e ítems.
     */
    public QuotationDtos.QuotationResponse update(UUID id,
                                                  QuotationDtos.UpdateQuotation request,
                                                  CurrentUser currentUser,
                                                  String bearerToken) {
        if (request.items() != null) {
            if (request.items().isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_QUOTATION_ITEMS",
                        "La cotización debe incluir al menos un producto");
            }
            validateNoDuplicateVariants(request.items());
        }

        // Fase 1: Lectura y validaciones previas (transacción breve readOnly)
        QuotationMapper.UpdatePrep prep = quotationTxService.loadForUpdate(id, request);

        UUID targetBranchId = request.branchId() != null ? request.branchId() : prep.originalBranchId();
        boolean branchChanged = !targetBranchId.equals(prep.originalBranchId());

        // Fase 2: Llamadas HTTP externas FUERA de transacción de base de datos
        String resolvedBranchName = null;
        if (branchChanged) {
            resolvedBranchName = AuthSnapshotResolver.resolveBranchName(authClient, securityService, targetBranchId, bearerToken, true);
        }

        boolean recalculateItems = request.items() != null || branchChanged;
        QuotationMapper.CalculationResult recalculated = null;
        if (recalculateItems) {
            List<QuotationDtos.CreateItem> itemsToCalculate = request.items() != null ? request.items() : prep.existingItems();
            recalculated = calculateLinesFromCatalog(itemsToCalculate, targetBranchId, bearerToken);

            BigDecimal effectiveDiscount = request.discountAmount() != null
                    ? MoneyUtils.scale(request.discountAmount())
                    : prep.originalDiscountAmount();
            if (effectiveDiscount.compareTo(recalculated.subtotal()) > 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_AMOUNT",
                        "El descuento (" + effectiveDiscount + ") no puede superar el nuevo subtotal (" + recalculated.subtotal() + ")");
            }
        } else if (request.discountAmount() != null) {
            BigDecimal scaledDiscount = MoneyUtils.scale(request.discountAmount());
            if (scaledDiscount.compareTo(prep.originalSubtotal()) > 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_AMOUNT",
                        "El descuento (" + scaledDiscount + ") no puede superar el subtotal (" + prep.originalSubtotal() + ")");
            }
        }

        // Fase 3: Transacción local atómica con bloqueo de fila y control optimista de versión
        return quotationTxService.applyUpdate(
                id, request, prep, branchChanged, targetBranchId, resolvedBranchName, recalculated, currentUser
        );
    }

    /**
     * Convierte una cotización a venta comercial de forma atómica e idempotente.
     * Mantiene los precios pactados en la cotización y vincula ambos documentos.
     * Si ocurre un fallo intermedio o reintento, reutiliza el borrador existente sin duplicar ventas.
     */
    public SaleDtos.SaleResponse convertToSale(
            UUID quotationId,
            QuotationDtos.ConvertQuotationRequest request,
            String idempotencyKey,
            CurrentUser currentUser,
            String bearerToken
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_IDEMPOTENCY_KEY",
                    "La cabecera 'Idempotency-Key' es requerida para convertir una cotización");
        }

        String reqHash = idempotencyService.computeHash("convert:" + quotationId);
        Optional<IdempotencyRecord> existingOpt = idempotencyService.find(idempotencyKey);
        idempotencyService.validateNotConflicting(existingOpt, reqHash);

        if (existingOpt.isPresent()) {
            log.info("Conversión idempotente detectada para key {}", idempotencyKey);
            UUID saleId = UUID.fromString(existingOpt.get().getResourceId());
            return saleConfirmationTxService.getSaleResponse(saleId);
        }

        // 1. Verificar si la cotización ya fue convertida previamente
        Quotation quotation = quotationRepository.findById(quotationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "QUOTATION_NOT_FOUND", "Cotización no encontrada"));
        securityService.enforceBranchAccess(quotation.getBranchId());

        if (quotation.getStatus() == QuotationStatus.CONVERTED && quotation.getConvertedSaleId() != null) {
            SaleDtos.SaleResponse alreadyConverted = saleConfirmationTxService.getSaleResponse(quotation.getConvertedSaleId());
            idempotencyService.record(idempotencyKey, "QuotationConversion", alreadyConverted.id().toString(), reqHash, 200, alreadyConverted);
            return alreadyConverted;
        }

        if (quotation.getStatus() != QuotationStatus.ACTIVE) {
            throw new ApiException(HttpStatus.CONFLICT, "QUOTATION_NOT_ACTIVE",
                    "La cotización ya fue convertida o no se encuentra en estado ACTIVA");
        }

        // 2. Comprobar si ya existe un borrador de venta vinculado a esta cotización (recuperación de intento previo)
        Optional<com.kiments.salescustomers.sales.domain.Sale> existingSaleOpt = saleRepository.findFirstByQuotationId(quotationId);
        UUID targetSaleId;

        if (existingSaleOpt.isPresent()) {
            com.kiments.salescustomers.sales.domain.Sale existingSale = existingSaleOpt.get();
            if (existingSale.getCommercialStatus() == com.kiments.salescustomers.sales.domain.CommercialStatus.CONFIRMED) {
                quotationTxService.markQuotationConverted(quotationId, existingSale.getId(), currentUser);
                SaleDtos.SaleResponse confirmed = saleConfirmationTxService.getSaleResponse(existingSale.getId());
                idempotencyService.record(idempotencyKey, "QuotationConversion", confirmed.id().toString(), reqHash, 200, confirmed);
                return confirmed;
            }
            log.info("Reutilizando borrador de venta existente {} para cotización {}", existingSale.getId(), quotationId);
            targetSaleId = existingSale.getId();
        } else {
            SaleDtos.SaleResponse draft = quotationTxService.createSaleDraftFromQuotation(quotationId, request, currentUser, bearerToken);
            targetSaleId = draft.id();
        }

        // 3. Confirmar la venta (descuenta inventario y emite documento interno)
        SaleDtos.SaleResponse confirmed = saleService.confirm(targetSaleId, idempotencyKey + "-confirm", currentUser, bearerToken);

        // 4. Marcar cotización como CONVERTED
        quotationTxService.markQuotationConverted(quotationId, confirmed.id(), currentUser);

        idempotencyService.record(idempotencyKey, "QuotationConversion", confirmed.id().toString(), reqHash, 200, confirmed);
        return confirmed;
    }

    private void validateNoDuplicateVariants(List<QuotationDtos.CreateItem> items) {
        Set<UUID> seen = new HashSet<>();
        for (QuotationDtos.CreateItem item : items) {
            if (!seen.add(item.variantId())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "DUPLICATE_VARIANT_IN_ITEMS",
                        "Variante duplicada en la lista de ítems (ID: " + item.variantId() +
                        "). Por favor consolide las cantidades en una sola línea.");
            }
        }
    }

    private QuotationMapper.CalculationResult calculateLinesFromCatalog(
            List<QuotationDtos.CreateItem> items,
            UUID branchId,
            String bearerToken
    ) {
        if (items == null || items.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_QUOTATION_ITEMS",
                    "La cotización debe incluir al menos un producto");
        }
        validateNoDuplicateVariants(items);

        BigDecimal runningSubtotal = BigDecimal.ZERO;
        List<QuotationMapper.CalculatedLine> lines = new ArrayList<>(items.size());

        for (QuotationDtos.CreateItem item : items) {
            CatalogClientPort.VariantSnapshot snapshot = catalogClient.getVariant(item.variantId(), branchId, bearerToken);
            if (!snapshot.enabled()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VARIANT_DISABLED",
                        "La variante '" + snapshot.productName() + " (" + snapshot.sku() + ")' se encuentra desactivada en el catálogo");
            }

            BigDecimal unitPrice = item.priceType() == PriceType.WHOLESALE
                    ? (snapshot.wholesalePrice() != null ? snapshot.wholesalePrice() : snapshot.price())
                    : snapshot.price();
            unitPrice = MoneyUtils.scale(unitPrice);

            BigDecimal lineSubtotal = unitPrice.multiply(BigDecimal.valueOf(item.quantity()))
                    .setScale(MoneyUtils.SCALE, RoundingMode.HALF_UP);
            runningSubtotal = runningSubtotal.add(lineSubtotal);

            lines.add(new QuotationMapper.CalculatedLine(
                    snapshot, item.quantity(), item.priceType(), unitPrice, lineSubtotal, item.imageUrl()
            ));
        }

        return new QuotationMapper.CalculationResult(lines, MoneyUtils.scale(runningSubtotal));
    }
}
