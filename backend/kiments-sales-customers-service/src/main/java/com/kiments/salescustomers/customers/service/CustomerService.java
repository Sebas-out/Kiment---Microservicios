package com.kiments.salescustomers.customers.service;

import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.CustomerNormalizer;
import com.kiments.salescustomers.customers.domain.CustomerSortOption;
import com.kiments.salescustomers.customers.domain.DocumentType;
import com.kiments.salescustomers.customers.dto.CustomerDtos;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.customers.repository.CustomerSpecifications;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.sales.domain.CommercialStatus;
import com.kiments.salescustomers.sales.domain.Sale;
import com.kiments.salescustomers.sales.dto.SaleDtos;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.sales.service.SaleConfirmationTxService;
import com.kiments.salescustomers.security.CurrentUser;
import com.kiments.salescustomers.shared.MoneyUtils;
import com.kiments.salescustomers.shared.PageResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class CustomerService {

    private static final Logger log = LoggerFactory.getLogger(CustomerService.class);

    private final CustomerRepository repository;
    private final SaleRepository saleRepository;
    private final CustomerTxService txService;
    private final SaleConfirmationTxService saleConfirmationTxService;

    @Autowired
    public CustomerService(CustomerRepository repository,
                           SaleRepository saleRepository,
                           CustomerTxService txService,
                           SaleConfirmationTxService saleConfirmationTxService) {
        this.repository = repository;
        this.saleRepository = saleRepository;
        this.txService = txService;
        this.saleConfirmationTxService = saleConfirmationTxService;
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerDtos.Response> list(String query, DocumentType documentType, Boolean enabled, int page, int size) {
        return list(query, documentType, enabled, null, null, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerDtos.Response> list(String query,
                                                    DocumentType documentType,
                                                    Boolean enabled,
                                                    String sortBy,
                                                    String sortDir,
                                                    String nameOrder,
                                                    int page,
                                                    int size) {
        int validatedPage = Math.max(0, page);
        int validatedSize = Math.clamp(size, 1, 100);
        CustomerSortOption sortOption = CustomerSortOption.resolve(sortBy, sortDir, nameOrder);

        Pageable pageable = sortOption.isNameSort()
                ? PageRequest.of(validatedPage, validatedSize, Sort.unsorted())
                : PageRequest.of(validatedPage, validatedSize, Sort.by(
                        sortOption.isAscending() ? Sort.Order.asc("createdAt") : Sort.Order.desc("createdAt"),
                        Sort.Order.asc("id")
                ));

        Page<Customer> customersPage = repository.findAll(
                CustomerSpecifications.filterAndSort(query, documentType, enabled, sortOption),
                pageable
        );
        return PageResponse.from(customersPage.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public CustomerDtos.Response getById(UUID id) {
        Customer customer = repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Cliente no encontrado"));
        return toResponse(customer);
    }

    @Transactional(readOnly = true)
    public CustomerDtos.Response getGeneric() {
        Customer generic = repository.findByGenericTrueAndDeletedAtIsNull()
                .orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "GENERIC_CUSTOMER_MISSING",
                        "El cliente genérico del sistema no se encuentra inicializado en la base de datos"));
        return toResponse(generic);
    }

    @Transactional(readOnly = true)
    public CustomerDtos.PurchaseSummary getPurchaseSummary(UUID id) {
        Customer customer = repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Cliente no encontrado"));

        long count = saleRepository.countConfirmedByCustomerId(id);
        BigDecimal totalSpent = saleRepository.sumTotalSpentByCustomerId(id);
        totalSpent = MoneyUtils.scale(totalSpent);
        Instant lastPurchase = saleRepository.findLastPurchaseDateByCustomerId(id);

        BigDecimal averageTicket = count > 0
                ? totalSpent.divide(BigDecimal.valueOf(count), MoneyUtils.SCALE, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        return new CustomerDtos.PurchaseSummary(
                customer.getId(),
                customer.getName(),
                count,
                totalSpent,
                lastPurchase,
                averageTicket
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<SaleDtos.SaleResponse> getCustomerSales(UUID id, int page, int size) {
        if (!repository.existsById(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Cliente no encontrado");
        }

        int validatedPage = Math.max(0, page);
        int validatedSize = Math.clamp(size, 1, 100);
        Pageable pageable = PageRequest.of(validatedPage, validatedSize, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));

        Page<Sale> salesPage = saleRepository.findByCustomerIdAndCommercialStatus(id, CommercialStatus.CONFIRMED, pageable);

        return PageResponse.from(salesPage.map(s -> {
            s.getItems().size();
            s.getPayments().forEach(p -> {
                if (p.getPaymentMethod() != null) {
                    p.getPaymentMethod().getId();
                }
            });
            return saleConfirmationTxService.toSaleResponse(s);
        }));
    }

    public CustomerDtos.Response create(CustomerDtos.Create request, CurrentUser currentUser) {
        try {
            return txService.createFormal(request, currentUser);
        } catch (DataIntegrityViolationException ex) {
            throw translateConstraintViolation(ex, request.documentType(),
                    CustomerNormalizer.normalizeDocumentNumber(request.documentType(), request.documentNumber()));
        }
    }

    public CustomerDtos.QuickResponse quickCreate(CustomerDtos.QuickCreate request, CurrentUser currentUser) {
        String normalizedPhone = CustomerNormalizer.normalizePhone(request.phone());
        try {
            return txService.findOrCreateQuick(request, currentUser);
        } catch (DataIntegrityViolationException ex) {
            log.info("Conflicto concurrente detectado al crear cliente rápido para teléfono {}. Resolviendo en nueva transacción.", normalizedPhone);
            return txService.resolveQuickAfterConcurrentConflict(normalizedPhone);
        }
    }

    public CustomerDtos.Response update(UUID id, CustomerDtos.Update request, CurrentUser currentUser) {
        try {
            return txService.update(id, request, currentUser);
        } catch (DataIntegrityViolationException ex) {
            throw translateConstraintViolation(ex, request.documentType(), request.documentNumber());
        }
    }

    public CustomerDtos.Response changeStatus(UUID id, boolean enabled, CurrentUser currentUser) {
        try {
            return txService.changeStatus(id, enabled, currentUser);
        } catch (DataIntegrityViolationException ex) {
            throw translateConstraintViolation(ex, null, null);
        }
    }

    @Transactional
    public void delete(UUID id, CurrentUser currentUser) {
        Customer customer = repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Cliente no encontrado"));

        if (customer.isGeneric()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "GENERIC_CUSTOMER_CANNOT_BE_DELETED",
                    "El cliente genérico del sistema no puede ser eliminado.");
        }

        customer.setDeletedAt(Instant.now());
        customer.setUpdatedBy(currentUser.userId().toString());
        repository.save(customer);
    }

    private ApiException translateConstraintViolation(DataIntegrityViolationException ex, DocumentType docType, String docNum) {
        String causeMsg = ex.getMostSpecificCause() != null ? ex.getMostSpecificCause().getMessage() : ex.getMessage();
        String lower = causeMsg != null ? causeMsg.toLowerCase(Locale.ROOT) : "";

        if (lower.contains("uq_customers_quick_phone")) {
            return new ApiException(HttpStatus.CONFLICT, "QUICK_CUSTOMER_CONFLICT",
                    "Ya existe un cliente rápido activo con el mismo número de teléfono.");
        }
        if (lower.contains("uq_customers_doc_normalized") || lower.contains("idx_customers_doc") || docNum != null) {
            String detail = (docType != null && docNum != null)
                    ? "Ya existe un cliente activo registrado con el " + docType + " " + docNum
                    : "Ya existe un cliente activo registrado con el mismo tipo y número de documento.";
            return new ApiException(HttpStatus.CONFLICT, "DOCUMENT_NUMBER_DUPLICATE", detail);
        }
        return new ApiException(HttpStatus.CONFLICT, "CUSTOMER_CONFLICT",
                "No se pudo guardar el cliente debido a una restricción de unicidad concurrente.");
    }

    public CustomerDtos.Response toResponse(Customer customer) {
        return txService.toResponse(customer);
    }
}
