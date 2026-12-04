package com.kiments.billing.invoice;

import com.kiments.billing.sunat.config.SunatEnvironment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface DailySummaryRepository extends JpaRepository<DailySummary, UUID> {

    @EntityGraph(attributePaths = {"company", "items", "items.invoice"})
    Optional<DailySummary> findDetailedById(UUID id);

    @Query("SELECT COALESCE(MAX(s.dailySequence), 0) FROM DailySummary s " +
           "WHERE s.company.id = :companyId AND s.environment = :env AND s.issueDate = :issueDate")
    int findMaxDailySequence(@Param("companyId") UUID companyId,
                             @Param("env") SunatEnvironment env,
                             @Param("issueDate") LocalDate issueDate);
}
