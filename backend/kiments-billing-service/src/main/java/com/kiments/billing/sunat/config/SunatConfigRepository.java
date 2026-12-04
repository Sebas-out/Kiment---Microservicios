package com.kiments.billing.sunat.config;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SunatConfigRepository extends JpaRepository<SunatConfig, UUID> {
    Optional<SunatConfig> findByCompanyId(UUID companyId);
}
