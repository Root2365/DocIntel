package com.docintel.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.docintel.backend.entity.PdfData;

public interface PdfDataRepository extends JpaRepository<PdfData, Long> {
}
