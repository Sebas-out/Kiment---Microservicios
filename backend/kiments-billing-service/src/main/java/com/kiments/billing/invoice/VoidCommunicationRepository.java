package com.kiments.billing.invoice;

import com.kiments.billing.sunat.config.SunatEnvironment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface VoidCommunicationRepository extends JpaRepository<VoidCommunication, UUID> {

    @EntityGraph(attributePaths = {"company", "items", "items.invoice"})
    Optional<VoidCommunication> findDetailedById(UUID id);

    @Query("SELECT COALESCE(MAX(v.dailySequence), 0) FROM VoidCommunication v " +
           "WHERE v.company.id = :companyId AND v.environment = :env AND v.issueDate = :issueDate")
    int findMaxDailySequence(@Param("companyId") UUID companyId,
                             @Param("env") SunatEnvironment env,
                             @Param("issueDate") LocalDate issueDate);
}
