package com.docintel.backend.Repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.docintel.backend.Entity.PdfDocument;

public interface PdfRepository extends JpaRepository<PdfDocument, Long> {

    List<PdfDocument> findByOwner_IdOrderByUploadedAtDesc(Long ownerId);

    @EntityGraph(attributePaths = "owner")
    List<PdfDocument> findAllByOrderByUploadedAtDesc();

    Optional<PdfDocument> findByIdAndOwner_Id(Long id, Long ownerId);

    @Modifying
    @Transactional
    @Query("update PdfDocument document set document.status = :status where document.id = :id")
    int updateStatusById(@Param("id") Long id, @Param("status") String status);

    @Modifying
    @Transactional
    @Query("""
            update PdfDocument document
            set document.status = 'FAILED'
            where document.status in ('PENDING', 'PROCESSING')
            """)
    int failStaleProcessingDocuments();
}
