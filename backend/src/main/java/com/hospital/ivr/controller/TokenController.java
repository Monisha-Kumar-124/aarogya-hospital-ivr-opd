package com.hospital.ivr.controller;

import com.hospital.ivr.entity.OpdToken;
import com.hospital.ivr.service.AuditService;
import com.hospital.ivr.service.TokenService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/tokens")
public class TokenController {

    private final TokenService tokenService;
    private final AuditService auditService;

    public TokenController(TokenService tokenService, AuditService auditService) {
        this.tokenService = tokenService;
        this.auditService = auditService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST','SECURITY_AUDITOR')")
    public Page<Map<String, Object>> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String deptCode,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate bookingDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return tokenService.search(search, deptCode, status, bookingDate, PageRequest.of(page, Math.min(size, 100)));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST')")
    public ResponseEntity<Map<String, Object>> book(@RequestBody Map<String, Object> req) {
        Long patientId = Long.valueOf(String.valueOf(req.get("patientId")));
        String deptCode = String.valueOf(req.get("departmentCode"));
        Long doctorId = req.get("doctorId") != null && !String.valueOf(req.get("doctorId")).isBlank()
                ? Long.valueOf(String.valueOf(req.get("doctorId"))) : null;
        LocalDate date = req.get("bookingDate") != null && !String.valueOf(req.get("bookingDate")).isBlank()
                ? LocalDate.parse(String.valueOf(req.get("bookingDate"))) : LocalDate.now();
        String notes = req.get("notes") != null ? String.valueOf(req.get("notes")) : null;
        OpdToken saved = tokenService.bookToken(patientId, deptCode, doctorId, date, "ADMIN", notes, null,
                auditService.currentUsername(), auditService.currentRole());
        return ResponseEntity.status(HttpStatus.CREATED).body(tokenService.toDto(saved));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST')")
    public Map<String, Object> cancel(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> req) {
        String reason = req != null && req.get("reason") != null ? String.valueOf(req.get("reason")) : "Cancelled by admin";
        return tokenService.toDto(tokenService.cancelToken(id, reason, auditService.currentUsername(), auditService.currentRole()));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST')")
    public Map<String, Object> updateStatus(@PathVariable Long id, @RequestBody Map<String, Object> req) {
        return tokenService.toDto(tokenService.updateStatus(id, String.valueOf(req.get("status"))));
    }
}
