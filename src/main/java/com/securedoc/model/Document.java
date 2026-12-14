package com.securedoc.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "documents")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class Document {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title;
    private String originalFileName;
    private String storedFileName;
    private String contentType;

    @Column(columnDefinition = "TEXT")
    private String extractedText;

    private String sensitivityLevel; // PUBLIC, INTERNAL, CONFIDENTIAL
    private String keywords;         // NLP-extracted top keywords
    private String detectedEntities; // NLP-detected NER / PII entities

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    private LocalDateTime uploadedAt;
}