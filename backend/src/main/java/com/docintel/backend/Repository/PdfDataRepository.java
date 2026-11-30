package com.docintel.backend.Repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.docintel.backend.Entity.PdfData;

public interface PdfDataRepository extends JpaRepository<PdfData, Long> {
}
