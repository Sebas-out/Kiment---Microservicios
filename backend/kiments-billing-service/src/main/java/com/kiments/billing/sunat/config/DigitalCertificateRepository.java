package com.kiments.billing.sunat.config;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface DigitalCertificateRepository extends JpaRepository<DigitalCertificate, UUID> {
    Optional<DigitalCertificate> findByCompanyIdAndActiveTrue(UUID companyId);
}
