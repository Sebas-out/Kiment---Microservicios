package com.kiments.billing.worker;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxJobRepository extends JpaRepository<OutboxJob, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from OutboxJob j where j.id=:id")
    java.util.Optional<OutboxJob> lockById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM OutboxJob j WHERE j.status = 'PENDING' AND j.nextRunAt <= :now ORDER BY j.nextRunAt ASC")
    List<OutboxJob> findDueJobsForUpdate(@Param("now") Instant now, Pageable pageable);

    @Modifying
    @Query("UPDATE OutboxJob j SET j.status = 'PENDING', j.lockedBy = NULL, j.lockedUntil = NULL, j.updatedAt = :now " +
           "WHERE j.status = 'LOCKED' AND j.lockedUntil < :now")
    int releaseExpiredLocks(@Param("now") Instant now);

    List<OutboxJob> findByAggregateIdOrderByCreatedAtDesc(UUID aggregateId);
}
