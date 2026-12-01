package com.docintel.backend.Repository;

import com.docintel.backend.Entity.DocumentChunk;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DocumentChunkRepository extends JpaRepository<DocumentChunk, Long> {

    List<DocumentChunk> findByDocument_IdOrderByChunkIndexAsc(Long documentId);

    @Modifying(flushAutomatically = true)
    @Query("delete from DocumentChunk chunk where chunk.document.id = :documentId")
    int deleteByDocument_Id(@Param("documentId") Long documentId);

    List<DocumentChunk> findByDocument_IdIn(List<Long> documentIds);
}
