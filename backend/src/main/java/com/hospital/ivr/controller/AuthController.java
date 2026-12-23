package com.hospital.ivr.controller;

import com.hospital.ivr.config.JwtService;
import com.hospital.ivr.entity.UserAccount;
import com.hospital.ivr.repository.UserRepository;
import com.hospital.ivr.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;

    public AuthController(UserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          JwtService jwtService,
                          AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginRequest req) {
        UserAccount user = userRepository.findByUsername(req.username().trim())
                .filter(UserAccount::isActive)
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            auditService.logActionAs(req.username(), "UNKNOWN", "LOGIN_FAILED", "USER", req.username(), "Invalid password");
            throw new BadCredentialsException("Invalid credentials");
        }

        String token = jwtService.generateToken(user.getId(), user.getUsername(), user.getRole(), user.getFullName());
        auditService.logActionAs(user.getUsername(), user.getRole(), "LOGIN_SUCCESS", "USER", user.getUsername(), "Authenticated via JWT");
        return Map.of(
                "token", token,
                "user", Map.of(
                        "id", user.getId(),
                        "username", user.getUsername(),
                        "fullName", user.getFullName(),
                        "email", user.getEmail() != null ? user.getEmail() : "",
                        "role", user.getRole()
                )
        );
    }

    @GetMapping("/me")
    public Map<String, Object> me() {
        String username = auditService.currentUsername();
        UserAccount user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BadCredentialsException("User not found"));
        return Map.of(
                "id", user.getId(),
                "username", user.getUsername(),
                "fullName", user.getFullName(),
                "role", user.getRole()
        );
    }
}
