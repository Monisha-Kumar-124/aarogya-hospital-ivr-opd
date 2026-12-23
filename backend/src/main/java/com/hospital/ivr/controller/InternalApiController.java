package com.hospital.ivr.controller;

import com.hospital.ivr.entity.RagAuditLog;
import com.hospital.ivr.repository.RagAuditLogRepository;
import com.hospital.ivr.service.AnalyticsService;
import com.hospital.ivr.service.AuditService;
import com.hospital.ivr.service.IvrService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Internal service-to-service endpoints callable ONLY by ai-service using X-Internal-Service-Key.
 * Guarantees ai-service never accesses MySQL directly.
 */
@RestController
@RequestMapping("/api/internal")
public class InternalApiController {

    private final AnalyticsService analyticsService;
    private final RagAuditLogRepository ragAuditLogRepository;
    private final AuditService auditService;
    private final IvrService ivrService;

    public InternalApiController(AnalyticsService analyticsService,
                                 RagAuditLogRepository ragAuditLogRepository,
                                 AuditService auditService,
                                 IvrService ivrService) {
        this.analyticsService = analyticsService;
        this.ragAuditLogRepository = ragAuditLogRepository;
        this.auditService = auditService;
        this.ivrService = ivrService;
    }

    @PostMapping("/analytics/query")
    public Map<String, Object> queryAnalytics(@RequestBody Map<String, Object> req) {
        String template = String.valueOf(req.get("template"));
        Integer days = req.get("days") != null ? Integer.valueOf(String.valueOf(req.get("days"))) : 30;
        String actor = String.valueOf(req.getOrDefault("actor", "ai-assistant"));
        String role = String.valueOf(req.getOrDefault("role", "INTERNAL_SERVICE"));
        return analyticsService.executeTemplate(template, days, actor, role);
    }

    @GetMapping("/departments")
    public List<Map<String, Object>> liveDepartments() {
        return ivrService.listLiveDepartments();
    }

    @GetMapping("/doctors")
    public List<Map<String, Object>> liveDoctors() {
        return ivrService.listLiveDoctors();
    }

    @PostMapping("/rag/audit")
    public Map<String, Object> logRagAudit(@RequestBody Map<String, Object> req) {
        RagAuditLog log = new RagAuditLog();
        log.setActorUsername(String.valueOf(req.getOrDefault("actorUsername", "unknown")));
        log.setActorRole(String.valueOf(req.getOrDefault("actorRole", "UNKNOWN")));
        log.setQueryText(String.valueOf(req.getOrDefault("queryText", "")));
        log.setAllowedLevels(String.valueOf(req.getOrDefault("allowedLevels", "public")));
        log.setRetrievedCount(Integer.parseInt(String.valueOf(req.getOrDefault("retrievedCount", 0))));
        log.setSourcesJson(String.valueOf(req.getOrDefault("sourcesJson", "[]")));
        log.setRetrievalStatus(String.valueOf(req.getOrDefault("retrievalStatus", "OK")));
        log.setSecurityFlagged(Boolean.parseBoolean(String.valueOf(req.getOrDefault("securityFlagged", false))));
        log.setLatencyMs(Integer.parseInt(String.valueOf(req.getOrDefault("latencyMs", 0))));
        log.setCreatedAt(LocalDateTime.now());
        RagAuditLog saved = ragAuditLogRepository.save(log);
        return Map.of("id", saved.getId(), "status", "logged");
    }

    @PostMapping("/security/events")
    public Map<String, Object> logSecurityEvent(@RequestBody Map<String, Object> req) {
        var saved = auditService.recordSecurityEvent(
                String.valueOf(req.getOrDefault("eventType", "SECURITY_ALERT")),
                String.valueOf(req.getOrDefault("severity", "MEDIUM")),
                String.valueOf(req.getOrDefault("actorUsername", "unknown")),
                String.valueOf(req.getOrDefault("actorRole", "UNKNOWN")),
                String.valueOf(req.getOrDefault("sourceComponent", "AI_SERVICE")),
                Boolean.parseBoolean(String.valueOf(req.getOrDefault("blocked", true))),
                String.valueOf(req.getOrDefault("summary", "Security event triggered")),
                String.valueOf(req.getOrDefault("details", ""))
        );
        return Map.of("id", saved.getId(), "status", "recorded");
    }
}
