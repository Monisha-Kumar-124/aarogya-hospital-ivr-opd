package com.hospital.ivr.controller;

import com.hospital.ivr.entity.SecurityEvent;
import com.hospital.ivr.exception.NotFoundException;
import com.hospital.ivr.repository.SecurityEventRepository;
import com.hospital.ivr.service.AiClientService;
import com.hospital.ivr.service.AuditService;
import com.hospital.ivr.service.RealtimeEventService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

@RestController
@RequestMapping("/api/security")
public class SecurityMonitoringController {

    private static final Set<String> VALID_REVIEW_STATUSES = Set.of("OPEN", "REVIEWED", "RESOLVED");

    private final SecurityEventRepository eventRepository;
    private final AiClientService aiClientService;
    private final AuditService auditService;
    private final RealtimeEventService eventService;

    public SecurityMonitoringController(SecurityEventRepository eventRepository,
                                        AiClientService aiClientService,
                                        AuditService auditService,
                                        RealtimeEventService eventService) {
        this.eventRepository = eventRepository;
        this.aiClientService = aiClientService;
        this.auditService = auditService;
        this.eventService = eventService;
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

    @GetMapping("/events/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR')")
    public SecurityEvent getEvent(@PathVariable Long id) {
        return eventRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Security event not found: " + id));
    }

    @GetMapping("/ivr-alerts")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR')")
    public Page<SecurityEvent> listIvrAlerts(
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String caller,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        LocalDateTime fromTs = parseStartDate(fromDate);
        LocalDateTime toTs = parseEndDate(toDate);
        return eventRepository.searchIvrAlerts(
                AuditService.IVR_SECURITY_SOURCE,
                blankToNull(severity),
                blankToNull(eventType),
                blankToNull(status),
                blankToNull(caller),
                fromTs,
                toTs,
                PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100))));
    }

    @GetMapping("/ivr-alerts/summary")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR')")
    public Map<String, Object> ivrAlertsSummary(@RequestParam(defaultValue = "14") int days) {
        int clampedDays = Math.max(1, Math.min(days, 90));
        String src = AuditService.IVR_SECURITY_SOURCE;

        long totalAttempts = eventRepository.countBySourceComponent(src);
        long blockedCount = eventRepository.countBySourceComponentAndBlockedTrue(src);
        long openCount = eventRepository.countBySourceComponentAndReviewStatus(src, "OPEN");

        Map<String, Long> sevCounts = new LinkedHashMap<>();
        sevCounts.put("LOW", 0L);
        sevCounts.put("MEDIUM", 0L);
        sevCounts.put("HIGH", 0L);
        sevCounts.put("CRITICAL", 0L);
        for (Object[] row : eventRepository.countIvrBySeverity(src)) {
            String sev = String.valueOf(row[0]).toUpperCase();
            sevCounts.put(sev, ((Number) row[1]).longValue());
        }

        List<Map<String, Object>> bySeverity = sevCounts.entrySet().stream()
                .map(e -> Map.<String, Object>of("label", e.getKey(), "value", e.getValue()))
                .toList();

        List<Map<String, Object>> byCategory = eventRepository.countIvrByEventType(src).stream()
                .map(r -> Map.<String, Object>of("label", String.valueOf(r[0]), "value", ((Number) r[1]).longValue()))
                .toList();

        List<Map<String, Object>> suspiciousCallers = eventRepository
                .findSuspiciousCallers(src, PageRequest.of(0, 10)).stream()
                .map(r -> {
                    int maxSevNum = r[5] != null ? ((Number) r[5]).intValue() : 1;
                    String maxSev = switch (maxSevNum) {
                        case 4 -> "CRITICAL";
                        case 3 -> "HIGH";
                        case 2 -> "MEDIUM";
                        default -> "LOW";
                    };
                    boolean flagged = r[3] != null && ((Number) r[3]).longValue() > 0;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("callerIdentifier", String.valueOf(r[0]));
                    m.put("attemptCount", ((Number) r[1]).longValue());
                    m.put("maxRiskScore", r[2] != null ? ((Number) r[2]).intValue() : 0);
                    m.put("flagged", flagged);
                    m.put("lastSeenAt", r[4] != null ? r[4].toString() : null);
                    m.put("highestSeverity", maxSev);
                    return m;
                }).toList();

        long flaggedCallersCount = suspiciousCallers.stream()
                .filter(c -> Boolean.TRUE.equals(c.get("flagged")))
                .count();

        LocalDateTime since = LocalDate.now().minusDays(clampedDays - 1L).atStartOfDay();
        List<Map<String, Object>> timeline = eventRepository.ivrTimeline(src, since).stream()
                .map(r -> Map.<String, Object>of(
                        "date", String.valueOf(r[0]),
                        "total", ((Number) r[1]).longValue(),
                        "highOrCritical", r[2] != null ? ((Number) r[2]).longValue() : 0L
                ))
                .toList();

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("totalAttempts", totalAttempts);
        resp.put("blockedCount", blockedCount);
        resp.put("openCount", openCount);
        resp.put("flaggedCallersCount", flaggedCallersCount);
        resp.put("low", sevCounts.get("LOW"));
        resp.put("medium", sevCounts.get("MEDIUM"));
        resp.put("high", sevCounts.get("HIGH"));
        resp.put("critical", sevCounts.get("CRITICAL"));
        resp.put("bySeverity", bySeverity);
        resp.put("byCategory", byCategory);
        resp.put("suspiciousCallers", suspiciousCallers);
        resp.put("timeline", timeline);
        return resp;
    }

    @PatchMapping("/events/{id}/status")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR')")
    public SecurityEvent updateEventStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        SecurityEvent ev = eventRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Security event not found: " + id));
        String status = body != null && body.get("status") != null ? body.get("status").trim().toUpperCase() : "";
        if (!VALID_REVIEW_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Invalid review status. Allowed: OPEN, REVIEWED, RESOLVED");
        }
        String notes = body != null && body.get("notes") != null ? body.get("notes").trim() : null;
        if (notes != null && notes.length() > 250) {
            notes = notes.substring(0, 250);
        }

        ev.setReviewStatus(status);
        ev.setReviewedBy(auditService.currentUsername());
        ev.setReviewedAt(LocalDateTime.now());
        ev.setReviewNotes(notes);
        SecurityEvent saved = eventRepository.save(ev);

        auditService.logAction("SECURITY_ALERT_UPDATED", "SECURITY_EVENT", String.valueOf(saved.getId()),
                "Marked alert #" + saved.getId() + " as " + status + (notes != null && !notes.isBlank() ? " | notes=" + notes : ""));
        eventService.broadcast("SECURITY_EVENT_UPDATED", Map.of(
                "id", saved.getId(),
                "reviewStatus", saved.getReviewStatus(),
                "reviewedBy", saved.getReviewedBy()
        ));
        return saved;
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
                "low", eventRepository.countBySeverity("LOW"),
                "ivrAlertsTotal", eventRepository.countBySourceComponent(AuditService.IVR_SECURITY_SOURCE),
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

    private String blankToNull(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }

    private LocalDateTime parseStartDate(String dateStr) {
        String s = blankToNull(dateStr);
        if (s == null) return null;
        return LocalDate.parse(s).atStartOfDay();
    }

    private LocalDateTime parseEndDate(String dateStr) {
        String s = blankToNull(dateStr);
        if (s == null) return null;
        return LocalDate.parse(s).atTime(LocalTime.MAX);
    }
}
