package com.docintel.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "document_data")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PdfData {

    @Id
    @Column(name = "document_id", nullable = false)
    private Long documentId;

    @Column(name = "data", nullable = false, columnDefinition = "BYTEA")
    private byte[] data;
}
