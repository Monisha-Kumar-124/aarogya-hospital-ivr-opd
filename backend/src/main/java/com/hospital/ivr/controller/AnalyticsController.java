package com.hospital.ivr.controller;

import com.hospital.ivr.service.AnalyticsService;
import com.hospital.ivr.service.AuditService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final AuditService auditService;

    public AnalyticsController(AnalyticsService analyticsService, AuditService auditService) {
        this.analyticsService = analyticsService;
        this.auditService = auditService;
    }

    @GetMapping("/templates")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR','RECEPTIONIST')")
    public Set<String> templates() {
        return AnalyticsService.ALLOWED_TEMPLATES;
    }

    @GetMapping("/{template}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR','RECEPTIONIST')")
    public Map<String, Object> query(@PathVariable String template, @RequestParam(defaultValue = "30") int days) {
        return analyticsService.executeTemplate(template, days, auditService.currentUsername(), auditService.currentRole());
    }
}
