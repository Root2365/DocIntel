package com.docintel.backend.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.entity.DocumentStatus;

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
            set document.status = com.docintel.backend.entity.DocumentStatus.PROCESSING
            where document.id = :id
              and document.status = com.docintel.backend.entity.DocumentStatus.PENDING
            """)
    int claimPendingDocument(@Param("id") Long id);

    @Modifying
    @Transactional
    @Query("""
            update PdfDocument document
            set document.status = com.docintel.backend.entity.DocumentStatus.PENDING
            where document.id = :id
              and document.status = com.docintel.backend.entity.DocumentStatus.FAILED
            """)
    int resetFailedDocument(@Param("id") Long id);

    @Modifying
    @Transactional
    @Query("""
            update PdfDocument document
            set document.status = com.docintel.backend.entity.DocumentStatus.FAILED
            where document.status in (
                com.docintel.backend.entity.DocumentStatus.PENDING,
                com.docintel.backend.entity.DocumentStatus.PROCESSING
            )
            """)
    int failStaleProcessingDocuments();
}
