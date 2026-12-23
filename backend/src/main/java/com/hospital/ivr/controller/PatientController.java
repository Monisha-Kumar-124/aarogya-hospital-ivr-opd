package com.hospital.ivr.controller;

import com.hospital.ivr.entity.Patient;
import com.hospital.ivr.service.AuditService;
import com.hospital.ivr.service.PatientService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/patients")
public class PatientController {

    private final PatientService patientService;
    private final AuditService auditService;

    public PatientController(PatientService patientService, AuditService auditService) {
        this.patientService = patientService;
        this.auditService = auditService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST','SECURITY_AUDITOR')")
    public Page<Map<String, Object>> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Boolean abhaLinked,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return patientService.search(search, status, category, abhaLinked, PageRequest.of(page, Math.min(size, 100)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST','SECURITY_AUDITOR')")
    public Map<String, Object> details(@PathVariable Long id) {
        return patientService.getDetails(id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST')")
    public ResponseEntity<Map<String, Object>> register(@RequestBody Map<String, Object> req) {
        Patient saved = patientService.registerPatient(req, auditService.currentUsername(), auditService.currentRole(), null);
        return ResponseEntity.status(HttpStatus.CREATED).body(patientService.toDto(saved, auditService.isPrivilegedViewer()));
    }
}
