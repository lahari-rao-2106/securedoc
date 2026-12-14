# SecureDoc – Secure Document Sharing & Access Management System

A Spring Boot and PostgreSQL backend service for secure document storage, role-based authentication, and time-bound access control.

## Tech Stack
- **Backend:** Java 25, Spring Boot 4.2, Spring Security, Spring Data JPA (Hibernate)
- **Database:** PostgreSQL
- **Upcoming:** Python NLP Sensitivity & Keyword Classification Microservice

## Core Features (v1)
- **Authentication:** User registration with BCrypt password hashing (`POST /api/auth/register`).
- **UUID-Protected Storage:** Files are stored with randomized UUIDs to prevent direct path enumeration (`POST /api/documents/upload`).
- **Time-Bound Sharing:** Owners can grant temporary download permissions with automatic expiration (`POST /api/documents/{docId}/share`).
- **Access Enforcement:** Download endpoint validates ownership or active, non-expired share records (`GET /api/documents/{docId}/download`).