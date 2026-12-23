package com.hospital.ivr.controller;

import com.hospital.ivr.repository.SecurityEventRepository;
import com.hospital.ivr.service.AiClientService;
import com.hospital.ivr.service.AuditService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/security")
public class SecurityMonitoringController {

    private final SecurityEventRepository eventRepository;
    private final AiClientService aiClientService;
    private final AuditService auditService;

    public SecurityMonitoringController(SecurityEventRepository eventRepository,
                                        AiClientService aiClientService,
                                        AuditService auditService) {
        this.eventRepository = eventRepository;
        this.aiClientService = aiClientService;
        this.auditService = auditService;
    }

    @GetMapping("/events")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR')")
    public Page<?> listEvents(
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String severity,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return eventRepository.searchEvents(eventType, severity, PageRequest.of(page, Math.min(size, 100)));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR')")
    public Map<String, Object> summary() {
        List<Map<String, Object>> byType = eventRepository.countByEventType().stream()
                .map(r -> Map.<String, Object>of("label", String.valueOf(r[0]), "value", ((Number) r[1]).longValue()))
                .toList();
        return Map.of(
                "total", eventRepository.count(),
                "blocked", eventRepository.countByBlockedTrue(),
                "high", eventRepository.countBySeverity("HIGH"),
                "critical", eventRepository.countBySeverity("CRITICAL"),
                "medium", eventRepository.countBySeverity("MEDIUM"),
                "byType", byType
        );
    }

    @PostMapping("/probe")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR')")
    public Map<String, Object> runSecurityProbe() {
        Map<String, Object> res = aiClientService.runSecuritySelfTest(auditService.currentUsername(), auditService.currentRole());
        auditService.logAction("SECURITY_PROBE_EXECUTED", "RAG_SECURITY", "SELF_TEST", "Executed live RAG security probe suite");
        return res;
    }
}
