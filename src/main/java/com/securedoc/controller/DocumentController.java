package com.securedoc.controller;

import com.securedoc.model.*;
import com.securedoc.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.*;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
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

    private final RestClient restClient = RestClient.create("http://127.0.0.1:8001");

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

        String sensitivity = "INTERNAL";
        String keywords = "";
        String entities = "";
        try {
            Map<String, Object> nlpResponse = restClient.post()
                    .uri("/analyze")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", textPreview))
                    .retrieve()
                    .body(Map.class);

            if (nlpResponse != null) {
                sensitivity = String.valueOf(nlpResponse.getOrDefault("sensitivityLevel", "INTERNAL"));
                keywords = String.join(", ", (List<String>) nlpResponse.getOrDefault("keywords", List.of()));
                entities = String.join(", ", (List<String>) nlpResponse.getOrDefault("entities", List.of()));
            }
        } catch (Exception e) {
            System.out.println("NLP service unavailable, defaulting sensitivity to INTERNAL: " + e.getMessage());
        }

        Document doc = Document.builder()
                .title(title)
                .originalFileName(file.getOriginalFilename())
                .storedFileName(storedName)
                .contentType(file.getContentType())
                .extractedText(textPreview)
                .sensitivityLevel(sensitivity)
                .keywords(keywords)
                .detectedEntities(entities)
                .owner(owner)
                .uploadedAt(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(documentRepository.save(doc));
    }

    @GetMapping("/my")
    public ResponseEntity<?> myDocuments(Authentication auth) {
        User owner = userRepository.findByEmail(auth.getName()).orElseThrow();
        return ResponseEntity.ok(documentRepository.findByOwnerId(owner.getId()));
    }

    @GetMapping("/shared-with-me")
    public ResponseEntity<?> sharedWithMe(Authentication auth) {
        User currentUser = userRepository.findByEmail(auth.getName()).orElseThrow();
        var sharedDocs = accessRepository.findBySharedWithId(currentUser.getId())
                .stream()
                .filter(acc -> acc.getExpiresAt().isAfter(LocalDateTime.now()))
                .map(acc -> {
                    Document d = acc.getDocument();
                    var item = new LinkedHashMap<String, Object>();
                    item.put("id", d.getId());
                    item.put("title", d.getTitle());
                    item.put("originalFileName", d.getOriginalFileName());
                    item.put("sensitivityLevel", d.getSensitivityLevel());
                    item.put("keywords", d.getKeywords());
                    item.put("ownerEmail", d.getOwner().getEmail());
                    item.put("expiresAt", acc.getExpiresAt().toString());
                    return item;
                })
                .toList();
        return ResponseEntity.ok(sharedDocs);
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

        String targetEmail = req.get("email") != null ? req.get("email").toString().trim() : "";
        Optional<User> targetOpt = userRepository.findByEmail(targetEmail);
        if (targetOpt.isEmpty()) {
            return ResponseEntity.badRequest().body("Recipient email '" + targetEmail + "' is not registered yet!");
        }

        User targetUser = targetOpt.get();
        int hours = Integer.parseInt(req.getOrDefault("expiresInHours", 24).toString());

        DocumentAccess access = accessRepository.findByDocumentIdAndSharedWithId(docId, targetUser.getId())
                .orElse(DocumentAccess.builder()
                        .document(doc)
                        .sharedWith(targetUser)
                        .permission(DocumentAccess.Permission.DOWNLOAD)
                        .build());

        access.setExpiresAt(LocalDateTime.now().plusHours(hours));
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