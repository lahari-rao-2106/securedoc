package com.securedoc.repository;

import com.securedoc.model.DocumentAccess;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface DocumentAccessRepository extends JpaRepository<DocumentAccess, Long> {
    Optional<DocumentAccess> findByDocumentIdAndSharedWithId(Long documentId, Long sharedWithId);
    List<DocumentAccess> findBySharedWithId(Long sharedWithId);
}