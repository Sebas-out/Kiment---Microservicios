package com.kiments.salescustomers.payments.repository;

import com.kiments.salescustomers.payments.domain.PaymentMethod;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentMethodRepository extends JpaRepository<PaymentMethod, UUID> {
    Optional<PaymentMethod> findByCodeIgnoreCase(String code);
    boolean existsByCodeIgnoreCase(String code);
    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);
    List<PaymentMethod> findAllByOrderByCreatedAtAsc();
    List<PaymentMethod> findAllByEnabledTrueOrderByCreatedAtAsc();
}
