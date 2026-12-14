package com.docintel.backend.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.docintel.backend.entity.DocumentStatus;
import com.docintel.backend.entity.PdfDocument;

public interface PdfRepository extends JpaRepository<PdfDocument, Long> {

    List<PdfDocument> findByOwner_IdOrderByUploadedAtDesc(Long ownerId);

    @EntityGraph(attributePaths = "owner")
    List<PdfDocument> findAllByOrderByUploadedAtDesc();

    Optional<PdfDocument> findByIdAndOwner_Id(Long id, Long ownerId);

    @Modifying
    @Transactional
    @Query("update PdfDocument document set document.status = :status where document.id = :id")
    int updateStatusById(@Param("id") Long id, @Param("status") DocumentStatus status);

    @Modifying
    @Transactional
    @Query("""
                        update PdfDocument document
                        set document.status = com.docintel.backend.entity.DocumentStatus.PROCESSING,
                                document.processingStartedAt = CURRENT_TIMESTAMP
            where document.id = :id
              and document.status = com.docintel.backend.entity.DocumentStatus.PENDING
            """)
    int claimPendingDocument(@Param("id") Long id);

    @Modifying
    @Transactional
    @Query("""
                        update PdfDocument document
                        set document.status = com.docintel.backend.entity.DocumentStatus.PENDING,
                                document.processingStartedAt = null
            where document.id = :id
              and document.status = com.docintel.backend.entity.DocumentStatus.FAILED
            """)
    int resetFailedDocument(@Param("id") Long id);

                @Modifying
                @Transactional
                @Query("""
                                                update PdfDocument document
                                                set document.status = com.docintel.backend.entity.DocumentStatus.FAILED,
                                                                document.processingStartedAt = null
                                                where document.status = com.docintel.backend.entity.DocumentStatus.PROCESSING
                                                        and (document.processingStartedAt is null
                                                                         or document.processingStartedAt < :cutoff)
                                                """)
                int failTimedOutProcessingDocuments(@Param("cutoff") LocalDateTime cutoff);

    @Modifying
    @Transactional
    @Query("""
                        update PdfDocument document
                        set document.status = com.docintel.backend.entity.DocumentStatus.FAILED,
                                document.processingStartedAt = null
            where document.status in (
                com.docintel.backend.entity.DocumentStatus.PENDING,
                com.docintel.backend.entity.DocumentStatus.PROCESSING
            )
            """)
    int failStaleProcessingDocuments();
}
