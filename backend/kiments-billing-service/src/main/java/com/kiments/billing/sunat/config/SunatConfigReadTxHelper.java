package com.kiments.billing.sunat.config;

import com.kiments.billing.company.Company;
import com.kiments.billing.company.CompanyService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lector transaccional corto de configuración SUNAT para evitar mantener conexiones BD abiertas
 * mientras testConfig realiza conectividad WSDL externa.
 */
@Service
public class SunatConfigReadTxHelper {

    public record ConfigSnapshot(
            Company company,
            SunatConfig config,
            DigitalCertificate activeCert
    ) {}

    private final CompanyService companyService;
    private final SunatConfigRepository configRepository;
    private final DigitalCertificateRepository certificateRepository;

    public SunatConfigReadTxHelper(CompanyService companyService,
                                   SunatConfigRepository configRepository,
                                   DigitalCertificateRepository certificateRepository) {
        this.companyService = companyService;
        this.configRepository = configRepository;
        this.certificateRepository = certificateRepository;
    }

    @Transactional(readOnly = true)
    public ConfigSnapshot loadSnapshot() {
        Company company = companyService.requirePrimaryEntity();
        SunatConfig config = configRepository.findByCompanyId(company.getId()).orElse(null);
        DigitalCertificate cert = certificateRepository.findByCompanyIdAndActiveTrue(company.getId()).orElse(null);
        return new ConfigSnapshot(company, config, cert);
    }
}
