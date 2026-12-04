package com.kiments.billing.series;

import com.kiments.billing.sunat.config.SunatEnvironment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FiscalSeriesRepository extends JpaRepository<FiscalSeries, UUID> {

    List<FiscalSeries> findByCompanyIdOrderByEnvironmentAscDocumentTypeAscSeriesCodeAsc(UUID companyId);

    List<FiscalSeries> findByCompanyIdAndEnvironmentOrderByDocumentTypeAscSeriesCodeAsc(
            UUID companyId, SunatEnvironment environment);

    boolean existsByCompanyIdAndEnvironmentAndDocumentTypeAndSeriesCode(
            UUID companyId, SunatEnvironment environment, FiscalDocumentType documentType, String seriesCode);

    boolean existsByCompanyIdAndEnvironmentAndDocumentTypeAndSeriesCodeAndIdNot(
            UUID companyId, SunatEnvironment environment, FiscalDocumentType documentType, String seriesCode, UUID id);

    Optional<FiscalSeries> findByCompanyIdAndEnvironmentAndDocumentTypeAndIsDefaultTrueAndEnabledTrue(
            UUID companyId, SunatEnvironment environment, FiscalDocumentType documentType);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM FiscalSeries s WHERE s.id = :id")
    Optional<FiscalSeries> findByIdWithLock(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM FiscalSeries s WHERE s.company.id = :companyId AND s.environment = :env " +
           "AND s.documentType = :docType AND s.seriesCode = :code AND s.enabled = TRUE")
    Optional<FiscalSeries> findActiveByCodeWithLock(
            @Param("companyId") UUID companyId,
            @Param("env") SunatEnvironment env,
            @Param("docType") FiscalDocumentType docType,
            @Param("code") String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM FiscalSeries s WHERE s.company.id = :companyId AND s.environment = :env " +
           "AND s.documentType = :docType AND s.enabled = TRUE ORDER BY s.isDefault DESC, s.seriesCode ASC")
    List<FiscalSeries> findActiveForTypeWithLock(
            @Param("companyId") UUID companyId,
            @Param("env") SunatEnvironment env,
            @Param("docType") FiscalDocumentType docType);
}
