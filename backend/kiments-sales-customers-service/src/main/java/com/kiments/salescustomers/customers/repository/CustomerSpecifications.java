package com.kiments.salescustomers.customers.repository;

import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.CustomerNormalizer;
import com.kiments.salescustomers.customers.domain.CustomerSortOption;
import com.kiments.salescustomers.customers.domain.DocumentType;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public final class CustomerSpecifications {

    private CustomerSpecifications() {}

    public static Specification<Customer> filterBy(String query, DocumentType documentType, Boolean enabled) {
        return filterAndSort(query, documentType, enabled, null);
    }

    public static Specification<Customer> filterAndSort(String query,
                                                        DocumentType documentType,
                                                        Boolean enabled,
                                                        CustomerSortOption sortOption) {
        return (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Excluir registros eliminados lógicamente
            predicates.add(cb.isNull(root.get("deletedAt")));

            if (documentType != null) {
                predicates.add(cb.equal(root.get("documentType"), documentType));
            }

            if (enabled != null) {
                predicates.add(cb.equal(root.get("enabled"), enabled));
            }

            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase() + "%";
                Predicate nameMatch = cb.like(cb.lower(root.get("name")), pattern);
                Predicate docMatch = cb.like(cb.lower(root.get("documentNumber")), pattern);
                Predicate phoneMatch = cb.like(cb.lower(root.get("phone")), pattern);

                List<Predicate> orPredicates = new ArrayList<>(List.of(nameMatch, docMatch, phoneMatch));
                String normalizedPhoneQuery = CustomerNormalizer.normalizePhone(query);
                if (normalizedPhoneQuery != null) {
                    orPredicates.add(cb.like(root.get("phoneNormalized"), "%" + normalizedPhoneQuery + "%"));
                }
                predicates.add(cb.or(orPredicates.toArray(new Predicate[0])));
            }

            if (sortOption != null && criteriaQuery != null) {
                Class<?> resultType = criteriaQuery.getResultType();
                boolean isCountQuery = resultType == Long.class || resultType == long.class;
                if (!isCountQuery) {
                    List<Order> orders;
                    if (sortOption.isNameSort()) {
                        Expression<String> naturalKey = cb.function("sales.customer_natural_sort_key", String.class, root.get("name"));
                        Expression<String> lowerName = cb.lower(root.get("name"));
                        orders = sortOption.isAscending()
                                ? List.of(cb.asc(naturalKey), cb.asc(lowerName), cb.asc(root.get("id")))
                                : List.of(cb.desc(naturalKey), cb.desc(lowerName), cb.asc(root.get("id")));
                    } else {
                        orders = sortOption.isAscending()
                                ? List.of(cb.asc(root.get("createdAt")), cb.asc(root.get("id")))
                                : List.of(cb.desc(root.get("createdAt")), cb.asc(root.get("id")));
                    }
                    criteriaQuery.orderBy(orders);
                }
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
