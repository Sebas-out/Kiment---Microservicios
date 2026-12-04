package com.kiments.salescustomers.payments.repository;

import com.kiments.salescustomers.payments.domain.BranchPaymentMethodSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface BranchPaymentMethodSettingRepository extends JpaRepository<BranchPaymentMethodSetting, UUID> {
    List<BranchPaymentMethodSetting> findByBranchId(UUID branchId);
    Optional<BranchPaymentMethodSetting> findByBranchIdAndPaymentMethodId(UUID branchId, UUID paymentMethodId);
    void deleteByBranchId(UUID branchId);
}
