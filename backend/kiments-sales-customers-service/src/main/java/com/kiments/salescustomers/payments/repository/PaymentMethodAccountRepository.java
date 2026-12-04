package com.kiments.salescustomers.payments.repository;

import com.kiments.salescustomers.payments.domain.PaymentMethodAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentMethodAccountRepository extends JpaRepository<PaymentMethodAccount, UUID> {
    List<PaymentMethodAccount> findByPaymentMethodIdOrderByCreatedAtAsc(UUID paymentMethodId);
    Optional<PaymentMethodAccount> findByIdAndPaymentMethodId(UUID id, UUID paymentMethodId);
    List<PaymentMethodAccount> findByPaymentMethodIdAndEnabledTrue(UUID paymentMethodId);
}
