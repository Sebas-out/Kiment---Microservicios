package com.kiments.billing.company;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface BranchFiscalSettingRepository extends JpaRepository<BranchFiscalSetting, UUID> {
    Optional<BranchFiscalSetting> findByBranchId(UUID branchId);
}
