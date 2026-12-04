package com.kiments.salescustomers.customers.service;

import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.CustomerNormalizer;
import com.kiments.salescustomers.customers.domain.DocumentType;
import com.kiments.salescustomers.customers.dto.CustomerDtos;
import com.kiments.salescustomers.customers.repository.CustomerRepository;
import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Componente transaccional dedicado para escrituras atómicas de clientes.
 * Permite que CustomerService capture violaciones de restricciones PostgreSQL fuera
 * del límite transaccional para resolver carreras concurrentes o responder HTTP 409 limpio.
 */
@Service
public class CustomerTxService {

    private static final Pattern DNI_PATTERN = Pattern.compile("^[0-9]{8}$");
    private static final Pattern RUC_PATTERN = Pattern.compile("^[0-9]{11}$");
    private static final Pattern CE_PASSPORT_PATTERN = Pattern.compile("^[A-Z0-9]{6,12}$");

    private final CustomerRepository repository;

    public CustomerTxService(CustomerRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public CustomerDtos.Response createFormal(CustomerDtos.Create request, CurrentUser currentUser) {
        String normalizedDoc = CustomerNormalizer.normalizeDocumentNumber(request.documentType(), request.documentNumber());
        validateDocumentFormat(request.documentType(), normalizedDoc);

        if (normalizedDoc != null && request.documentType() != DocumentType.SIN_DOCUMENTO) {
            if (repository.findActiveByNormalizedDocument(request.documentType(), normalizedDoc).isPresent()) {
                throw new ApiException(HttpStatus.CONFLICT, "DOCUMENT_NUMBER_DUPLICATE",
                        "Ya existe un cliente activo registrado con el " + request.documentType() + " " + normalizedDoc);
            }
        }

        String normalizedPhone = CustomerNormalizer.normalizePhone(request.phone());
        if (request.phone() != null && !request.phone().isBlank() && !isValidNormalizedPhone(normalizedPhone)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHONE_FORMAT",
                    "El teléfono no contiene una cantidad válida de dígitos");
        }

        Customer customer = new Customer(
                UUID.randomUUID(),
                request.name().trim(),
                request.documentType(),
                normalizedDoc,
                CustomerNormalizer.cleanOptionalText(request.phone()),
                CustomerNormalizer.cleanOptionalText(request.email()),
                CustomerNormalizer.cleanOptionalText(request.address()),
                request.enabled() != null ? request.enabled() : true,
                false,
                currentUser.userId().toString()
        );

        return toResponse(repository.saveAndFlush(customer));
    }

    @Transactional
    public CustomerDtos.QuickResponse findOrCreateQuick(CustomerDtos.QuickCreate request, CurrentUser currentUser) {
        String normalizedPhone = CustomerNormalizer.normalizePhone(request.phone());
        if (!isValidNormalizedPhone(normalizedPhone)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHONE_FORMAT",
                    "El número de teléfono o celular no tiene un formato válido");
        }

        List<Customer> allMatches = repository.findByPhoneNormalizedAndGenericFalseAndDeletedAtIsNullOrderByCreatedAtAscIdAsc(normalizedPhone);
        Optional<CustomerDtos.QuickResponse> resolved = evaluateQuickMatches(allMatches, normalizedPhone);
        if (resolved.isPresent()) {
            return resolved.get();
        }

        Customer customer = new Customer(
                UUID.randomUUID(),
                request.name().trim(),
                DocumentType.SIN_DOCUMENTO,
                null,
                normalizedPhone,
                CustomerNormalizer.cleanOptionalText(request.email()),
                CustomerNormalizer.cleanOptionalText(request.address()),
                true,
                false,
                currentUser.userId().toString()
        );

        Customer saved = repository.saveAndFlush(customer);
        return CustomerDtos.QuickResponse.from(toResponse(saved), true);
    }

    @Transactional(readOnly = true)
    public CustomerDtos.QuickResponse resolveQuickAfterConcurrentConflict(String normalizedPhone) {
        List<Customer> allMatches = repository.findByPhoneNormalizedAndGenericFalseAndDeletedAtIsNullOrderByCreatedAtAscIdAsc(normalizedPhone);
        return evaluateQuickMatches(allMatches, normalizedPhone)
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "QUICK_CUSTOMER_CONFLICT",
                        "Conflicto concurrente al registrar el cliente rápido para el teléfono " + normalizedPhone));
    }

    @Transactional
    public CustomerDtos.Response update(UUID id, CustomerDtos.Update request, CurrentUser currentUser) {
        Customer customer = repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Cliente no encontrado"));

        if (customer.isGeneric()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "GENERIC_CUSTOMER_CANNOT_BE_MODIFIED",
                    "El cliente genérico del sistema es inmutable y no puede modificarse.");
        }

        DocumentType targetType = request.documentType() != null ? request.documentType() : customer.getDocumentType();
        String rawNumber = request.documentNumber() != null ? request.documentNumber() : customer.getDocumentNumber();
        String targetNumber = CustomerNormalizer.normalizeDocumentNumber(targetType, rawNumber);

        validateDocumentFormat(targetType, targetNumber);

        if (targetNumber != null && targetType != DocumentType.SIN_DOCUMENTO) {
            if (repository.existsActiveByNormalizedDocumentExcludingId(targetType, targetNumber, id)) {
                throw new ApiException(HttpStatus.CONFLICT, "DOCUMENT_NUMBER_DUPLICATE",
                        "Ya existe otro cliente con el " + targetType + " " + targetNumber);
            }
        }

        if (request.name() != null && !request.name().isBlank()) {
            customer.setName(request.name().trim());
        }
        customer.setDocumentType(targetType);
        customer.setDocumentNumber(targetNumber);

        if (request.phone() != null) {
            if (!request.phone().isBlank() && !isValidNormalizedPhone(CustomerNormalizer.normalizePhone(request.phone()))) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHONE_FORMAT",
                        "El teléfono no contiene una cantidad válida de dígitos");
            }
            customer.setPhone(request.phone());
        }
        if (request.email() != null) {
            customer.setEmail(request.email());
        }
        if (request.address() != null) {
            customer.setAddress(request.address());
        }

        customer.setUpdatedBy(currentUser.userId().toString());
        return toResponse(repository.saveAndFlush(customer));
    }

    @Transactional
    public CustomerDtos.Response changeStatus(UUID id, boolean enabled, CurrentUser currentUser) {
        Customer customer = repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Cliente no encontrado"));

        if (customer.isGeneric()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "GENERIC_CUSTOMER_CANNOT_BE_MODIFIED",
                    "El cliente genérico del sistema no puede ser desactivado.");
        }

        if (enabled && isQuickCustomer(customer) && customer.getPhoneNormalized() != null) {
            List<Customer> samePhone = repository.findByPhoneNormalizedAndGenericFalseAndDeletedAtIsNullOrderByCreatedAtAscIdAsc(customer.getPhoneNormalized());
            boolean anotherActiveQuick = samePhone.stream()
                    .anyMatch(c -> !c.getId().equals(id) && c.isEnabled() && isQuickCustomer(c));
            if (anotherActiveQuick) {
                throw new ApiException(HttpStatus.CONFLICT, "QUICK_CUSTOMER_CONFLICT",
                        "Ya existe otro cliente rápido activo con el teléfono " + customer.getPhoneNormalized());
            }
        }

        customer.setEnabled(enabled);
        customer.setUpdatedBy(currentUser.userId().toString());
        return toResponse(repository.saveAndFlush(customer));
    }

    private Optional<CustomerDtos.QuickResponse> evaluateQuickMatches(List<Customer> allMatches, String normalizedPhone) {
        if (allMatches.size() > 1) {
            List<CustomerDtos.Candidate> candidates = allMatches.stream().map(this::toCandidate).toList();
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "MULTIPLE_CUSTOMERS_WITH_PHONE",
                    "Existen varios clientes asociados al teléfono " + normalizedPhone + ". Seleccione el cliente correspondiente.",
                    Map.of("normalizedPhone", normalizedPhone, "candidates", candidates)
            );
        }

        List<Customer> quickMatches = allMatches.stream().filter(this::isQuickCustomer).toList();
        if (quickMatches.size() == 1) {
            Customer match = quickMatches.get(0);
            if (!match.isEnabled()) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "INACTIVE_QUICK_CUSTOMER_EXISTS",
                        "Existe un cliente rápido desactivado con el teléfono " + normalizedPhone + ". Un usuario autorizado debe revisarlo manualmente.",
                        Map.of("normalizedPhone", normalizedPhone, "existingCustomer", toCandidate(match))
                );
            }
            return Optional.of(CustomerDtos.QuickResponse.from(toResponse(match), false));
        }

        return Optional.empty();
    }

    private boolean isQuickCustomer(Customer customer) {
        return !customer.isGeneric()
                && customer.getDocumentType() == DocumentType.SIN_DOCUMENTO
                && (customer.getDocumentNumber() == null || customer.getDocumentNumber().isBlank());
    }

    private boolean isValidNormalizedPhone(String normalizedPhone) {
        return normalizedPhone != null && normalizedPhone.length() >= 7 && normalizedPhone.length() <= 15;
    }

    public void validateDocumentFormat(DocumentType documentType, String normalizedDoc) {
        if (documentType == DocumentType.SIN_DOCUMENTO) {
            return;
        }

        if (normalizedDoc == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DOCUMENT_NUMBER_REQUIRED",
                    "Para el tipo de documento " + documentType + " debe ingresar un número de documento válido");
        }

        switch (documentType) {
            case DNI -> {
                if (!DNI_PATTERN.matcher(normalizedDoc).matches()) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DNI_FORMAT",
                            "El DNI debe contener exactamente 8 dígitos numéricos");
                }
            }
            case RUC -> {
                if (!RUC_PATTERN.matcher(normalizedDoc).matches()) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RUC_FORMAT",
                            "El RUC debe contener exactamente 11 dígitos numéricos");
                }
            }
            case CE, PASAPORTE -> {
                if (!CE_PASSPORT_PATTERN.matcher(normalizedDoc).matches()) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IDENTITY_FORMAT",
                            "El documento " + documentType + " debe ser alfanumérico de 6 a 12 caracteres");
                }
            }
            default -> {}
        }
    }

    private CustomerDtos.Candidate toCandidate(Customer c) {
        return new CustomerDtos.Candidate(
                c.getId(),
                c.getName(),
                c.getDocumentType(),
                c.getDocumentNumber(),
                c.getPhone(),
                c.isEnabled(),
                c.isGeneric(),
                c.getCreatedAt()
        );
    }

    public CustomerDtos.Response toResponse(Customer customer) {
        return new CustomerDtos.Response(
                customer.getId(),
                customer.getName(),
                customer.getDocumentType(),
                customer.getDocumentNumber(),
                customer.getPhone(),
                customer.getEmail(),
                customer.getAddress(),
                customer.isEnabled(),
                customer.isGeneric(),
                customer.getCreatedAt(),
                customer.getUpdatedAt(),
                customer.getCreatedBy(),
                customer.getUpdatedBy(),
                customer.getVersion()
        );
    }
}
