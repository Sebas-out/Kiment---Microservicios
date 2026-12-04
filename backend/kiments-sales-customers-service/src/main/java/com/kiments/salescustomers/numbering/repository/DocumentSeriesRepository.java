package com.kiments.salescustomers.numbering.repository;

import com.kiments.salescustomers.numbering.domain.DocumentSeries;
import com.kiments.salescustomers.numbering.domain.SeriesDocumentType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DocumentSeriesRepository extends JpaRepository<DocumentSeries, UUID> {

    List<DocumentSeries> findAllByOrderByDocumentTypeAscSeriesCodeAsc();

    Optional<DocumentSeries> findByDocumentTypeAndSeriesCode(SeriesDocumentType documentType, String seriesCode);

    boolean existsByDocumentTypeAndSeriesCode(SeriesDocumentType documentType, String seriesCode);

    boolean existsByDocumentTypeAndSeriesCodeAndIdNot(SeriesDocumentType documentType, String seriesCode, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM DocumentSeries s WHERE s.documentType = :type AND s.enabled = true ORDER BY s.createdAt ASC")
    List<DocumentSeries> findActiveWithLock(@Param("type") SeriesDocumentType type);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM DocumentSeries s WHERE s.documentType = :type AND s.seriesCode = :code AND s.enabled = true")
    Optional<DocumentSeries> findBySeriesCodeWithLock(@Param("type") SeriesDocumentType type, @Param("code") String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM DocumentSeries s WHERE s.id = :id")
    Optional<DocumentSeries> findByIdWithLock(@Param("id") UUID id);
}
