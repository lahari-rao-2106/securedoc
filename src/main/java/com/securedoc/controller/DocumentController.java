package com.securedoc.controller;

import com.securedoc.model.*;
import com.securedoc.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.*;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentRepository documentRepository;
    private final DocumentAccessRepository accessRepository;
    private final UserRepository userRepository;

    @Value("${file.upload-dir}")
    private String uploadDir;

    @PostMapping("/upload")
    public ResponseEntity<?> upload(@RequestParam("file") MultipartFile file,
                                    @RequestParam("title") String title,
                                    Authentication auth) throws IOException {
        User owner = userRepository.findByEmail(auth.getName()).orElseThrow();
        Path dirPath = Paths.get(uploadDir);
        Files.createDirectories(dirPath);

        String storedName = UUID.randomUUID() + "_" + file.getOriginalFilename();
        Files.copy(file.getInputStream(), dirPath.resolve(storedName), StandardCopyOption.REPLACE_EXISTING);

        String textPreview = "";
        if (file.getContentType() != null && file.getContentType().startsWith("text")) {
            textPreview = new String(file.getBytes(), StandardCharsets.UTF_8);
        }

        Document doc = Document.builder()
                .title(title)
                .originalFileName(file.getOriginalFilename())
                .storedFileName(storedName)
                .contentType(file.getContentType())
                .extractedText(textPreview)
                .sensitivityLevel("INTERNAL")
                .owner(owner)
                .uploadedAt(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(documentRepository.save(doc));
    }

    @PostMapping("/{docId}/share")
    public ResponseEntity<?> share(@PathVariable Long docId,
                                   @RequestBody Map<String, Object> req,
                                   Authentication auth) {
        User currentUser = userRepository.findByEmail(auth.getName()).orElseThrow();
        Document doc = documentRepository.findById(docId).orElseThrow();

        if (!doc.getOwner().getId().equals(currentUser.getId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Only the owner can share this document");
        }

        User targetUser = userRepository.findByEmail(req.get("email").toString())
                .orElseThrow(() -> new RuntimeException("Target user not found"));

        int hours = Integer.parseInt(req.getOrDefault("expiresInHours", 24).toString());

        DocumentAccess access = DocumentAccess.builder()
                .document(doc)
                .sharedWith(targetUser)
                .permission(DocumentAccess.Permission.DOWNLOAD)
                .expiresAt(LocalDateTime.now().plusHours(hours))
                .build();

        accessRepository.save(access);
        return ResponseEntity.ok(Map.of("message", "Shared successfully", "expiresAt", access.getExpiresAt()));
    }

    @GetMapping("/{docId}/download")
    public ResponseEntity<?> download(@PathVariable Long docId, Authentication auth) throws IOException {
        User currentUser = userRepository.findByEmail(auth.getName()).orElseThrow();
        Document doc = documentRepository.findById(docId).orElseThrow();

        boolean isOwner = doc.getOwner().getId().equals(currentUser.getId());
        boolean hasValidAccess = accessRepository.findByDocumentIdAndSharedWithId(docId, currentUser.getId())
                .map(acc -> acc.getExpiresAt().isAfter(LocalDateTime.now()))
                .orElse(false);

        if (!isOwner && !hasValidAccess) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Access denied or link expired");
        }

        Path filePath = Paths.get(uploadDir).resolve(doc.getStoredFileName());
        Resource resource = new UrlResource(filePath.toUri());

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(doc.getContentType() != null ? doc.getContentType() : "application/octet-stream"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + doc.getOriginalFileName() + "\"")
                .body(resource);
    }
}