package com.securedoc.controller;

import com.securedoc.model.User;
import com.securedoc.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody Map<String, String> req) {
        String email = req.get("email");
        if (userRepository.existsByEmail(email)) {
            return ResponseEntity.badRequest().body("Email already registered");
        }
        User user = User.builder()
                .email(email)
                .fullName(req.get("fullName"))
                .password(passwordEncoder.encode(req.get("password")))
                .role(User.Role.ROLE_USER)
                .build();
        userRepository.save(user);
        return ResponseEntity.ok(Map.of("message", "User registered", "userId", user.getId()));
    }
}