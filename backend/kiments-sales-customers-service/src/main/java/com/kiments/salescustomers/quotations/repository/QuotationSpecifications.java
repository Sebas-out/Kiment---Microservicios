package com.kiments.salescustomers.quotations.repository;

import com.kiments.salescustomers.quotations.domain.Quotation;
import com.kiments.salescustomers.quotations.domain.QuotationStatus;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class QuotationSpecifications {

    private QuotationSpecifications() {}

    public static Specification<Quotation> filterBy(
            String query,
            QuotationStatus status,
            UUID sellerId,
            UUID branchId,
            Instant from,
            Instant to
    ) {
        return (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (branchId != null) {
                predicates.add(cb.equal(root.get("branchId"), branchId));
            }

            if (sellerId != null) {
                predicates.add(cb.equal(root.get("sellerId"), sellerId));
            }

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }

            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }

            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }

            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase() + "%";
                Predicate numMatch = cb.like(cb.lower(root.get("quotationNumber")), pattern);
                Predicate custMatch = cb.like(cb.lower(root.get("customerNameSnapshot")), pattern);
                Predicate docMatch = cb.like(cb.lower(root.get("customerDocNumSnapshot")), pattern);
                Predicate phoneMatch = cb.like(cb.lower(root.get("customerPhoneSnapshot")), pattern);
                predicates.add(cb.or(numMatch, custMatch, docMatch, phoneMatch));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
