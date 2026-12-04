package com.kiments.salescustomers.sales.repository;

import com.kiments.salescustomers.sales.domain.CommercialStatus;
import com.kiments.salescustomers.sales.domain.Sale;
import com.kiments.salescustomers.sales.domain.SaleDocumentType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class SaleSpecifications {

    private SaleSpecifications() {}

    public static Specification<Sale> filterHistory(
            String query,
            String orderNumber,
            UUID customerId,
            UUID sellerId,
            UUID branchId,
            SaleDocumentType documentType,
            CommercialStatus status,
            Instant from,
            Instant to
    ) {
        return filterHistory(query, orderNumber, null, customerId, sellerId, branchId, documentType, status, from, to);
    }

    public static Specification<Sale> filterHistory(
            String query,
            String orderNumber,
            Long orderSequence,
            UUID customerId,
            UUID sellerId,
            UUID branchId,
            SaleDocumentType documentType,
            CommercialStatus status,
            Instant from,
            Instant to
    ) {
        return (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (branchId != null) {
                predicates.add(cb.equal(root.get("branchId"), branchId));
            }

            if (customerId != null) {
                predicates.add(cb.equal(root.get("customer").get("id"), customerId));
            }

            if (sellerId != null) {
                predicates.add(cb.equal(root.get("sellerId"), sellerId));
            }

            if (documentType != null) {
                predicates.add(cb.equal(root.get("documentType"), documentType));
            }

            if (status != null) {
                predicates.add(cb.equal(root.get("commercialStatus"), status));
            }

            if (orderNumber != null && !orderNumber.isBlank()) {
                predicates.add(cb.equal(root.get("orderNumber"), orderNumber.trim()));
            }

            if (orderSequence != null) {
                predicates.add(cb.equal(root.get("orderSequence"), orderSequence));
            }

            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }

            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }

            if (query != null && !query.isBlank()) {
                String trimmed = query.trim();
                String pattern = "%" + trimmed.toLowerCase() + "%";
                Predicate orderMatch = cb.like(cb.lower(root.get("orderNumber")), pattern);
                Predicate docMatch = cb.like(cb.lower(root.get("documentNumber")), pattern);
                Predicate customerMatch = cb.like(cb.lower(root.get("customerNameSnapshot")), pattern);
                Predicate docNumMatch = cb.like(cb.lower(root.get("customerDocNumSnapshot")), pattern);

                List<Predicate> orPredicates = new ArrayList<>(List.of(orderMatch, docMatch, customerMatch, docNumMatch));
                Long parsedSeq = parseShortSequenceQuery(trimmed);
                if (parsedSeq != null) {
                    orPredicates.add(cb.equal(root.get("orderSequence"), parsedSeq));
                }
                predicates.add(cb.or(orPredicates.toArray(new Predicate[0])));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static Long parseShortSequenceQuery(String trimmed) {
        String candidate = trimmed.startsWith("#") ? trimmed.substring(1).trim() : trimmed;
        if (candidate.isEmpty() || candidate.length() > 18 || !candidate.chars().allMatch(Character::isDigit)) {
            return null;
        }
        try {
            long val = Long.parseLong(candidate);
            return val > 0 ? val : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
