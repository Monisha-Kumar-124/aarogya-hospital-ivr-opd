package com.hospital.ivr.service;

import com.hospital.ivr.entity.AuditLog;
import com.hospital.ivr.entity.SecurityEvent;
import com.hospital.ivr.repository.AuditLogRepository;
import com.hospital.ivr.repository.SecurityEventRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class AuditService {

    public static final String IVR_SECURITY_SOURCE = "IVR_SECURITY";
    private static final Pattern PHONE_SCRUB = Pattern.compile("(?<!\\d)(?:\\+?91[- ]?)?[6-9]\\d{4}[- ]?\\d{5}(?!\\d)");
    private static final Pattern ABHA_SCRUB = Pattern.compile("DEMO-ABHA-\\d{4}-\\d{4}", Pattern.CASE_INSENSITIVE);

    private final AuditLogRepository auditLogRepository;
    private final SecurityEventRepository securityEventRepository;
    private final RealtimeEventService eventService;

    public AuditService(AuditLogRepository auditLogRepository,
                        SecurityEventRepository securityEventRepository,
                        RealtimeEventService eventService) {
        this.auditLogRepository = auditLogRepository;
        this.securityEventRepository = securityEventRepository;
        this.eventService = eventService;
    }

    public void logAction(String action, String entityType, String entityId, String details) {
        logActionAs(currentUsername(), currentRole(), action, entityType, entityId, details);
    }

    public void logActionAs(String actor, String role, String action, String entityType, String entityId, String details) {
        AuditLog entry = new AuditLog();
        entry.setActorUsername(actor != null ? actor : "system");
        entry.setActorRole(role != null ? role : "SYSTEM");
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setDetails(details);
        entry.setCreatedAt(LocalDateTime.now());
        auditLogRepository.save(entry);
    }

    public SecurityEvent recordSecurityEvent(String eventType, String severity, String actor, String role,
                                             String sourceComponent, boolean blocked, String summary, String details) {
        SecurityEvent ev = new SecurityEvent();
        ev.setEventType(eventType);
        ev.setSeverity(severity);
        ev.setActorUsername(actor);
        ev.setActorRole(role);
        ev.setSourceComponent(sourceComponent);
        ev.setBlocked(blocked);
        ev.setActionTaken(blocked ? "BLOCKED" : "ALERT");
        ev.setReviewStatus("OPEN");
        ev.setSummary(summary);
        ev.setDetails(details);
        ev.setCreatedAt(LocalDateTime.now());
        SecurityEvent saved = securityEventRepository.save(ev);
        eventService.broadcast("SECURITY_EVENT", Map.of(
                "id", saved.getId(),
                "eventType", saved.getEventType(),
                "severity", saved.getSeverity(),
                "sourceComponent", saved.getSourceComponent(),
                "blocked", saved.isBlocked(),
                "summary", saved.getSummary()
        ));
        return saved;
    }

    /**
     * Records an IVR unauthorized query / security event with masked caller identity,
     * sanitized query text (no unnecessary PII), repeat-attempt tracking, dynamic risk scoring,
     * and caller flagging without disconnecting legitimate patient calls.
     */
    public SecurityEvent recordIvrSecurityEvent(String eventType,
                                                String baseSeverity,
                                                String callerMobileRaw,
                                                String callSessionId,
                                                String rawQuery,
                                                String detectedIntent,
                                                String detectionReason,
                                                String actionTaken,
                                                boolean blocked) {
        String maskedCaller = (callerMobileRaw != null && !callerMobileRaw.isBlank())
                ? PatientService.maskMobile(callerMobileRaw)
                : "Private Caller";
        String safeQuery = sanitizeQueryForLog(rawQuery);
        String normBase = baseSeverity != null ? baseSeverity.toUpperCase() : "MEDIUM";
        String normType = truncate(eventType != null ? eventType : "UNAUTHORIZED_DB_INFO", 48);

        long sessionPrior = (callSessionId != null && !callSessionId.isBlank())
                ? securityEventRepository.countBySourceComponentAndCallSessionId(IVR_SECURITY_SOURCE, callSessionId)
                : 0L;
        long callerPrior = !"Private Caller".equals(maskedCaller)
                ? securityEventRepository.countBySourceComponentAndCallerIdentifierAndCreatedAtAfter(
                        IVR_SECURITY_SOURCE, maskedCaller, LocalDateTime.now().minusHours(24))
                : 0L;

        int repeatCount = (int) Math.max(sessionPrior, callerPrior) + 1;

        int baseScore = switch (normBase) {
            case "CRITICAL" -> 90;
            case "HIGH" -> 70;
            case "LOW" -> 20;
            default -> 45;
        };
        int riskScore = Math.min(100, baseScore + (repeatCount - 1) * 15);

        String finalSeverity = normBase;
        boolean callerFlagged = false;
        if ("HIGH".equals(normBase) || "CRITICAL".equals(normBase)) {
            callerFlagged = true;
            if (repeatCount >= 3 || ("SUSPICIOUS_SECURITY_ATTACK".equals(normType) && repeatCount >= 3)) {
                finalSeverity = "CRITICAL";
            }
        } else if (repeatCount >= 4) {
            finalSeverity = "CRITICAL";
            callerFlagged = true;
        } else if (repeatCount >= 2) {
            finalSeverity = "HIGH";
            callerFlagged = true;
        }

        String summary = truncate(
                "IVR " + normType.replace('_', ' ').toLowerCase() + " refused (" + maskedCaller + ", attempt #" + repeatCount + ")",
                250);

        SecurityEvent ev = new SecurityEvent();
        ev.setEventType(normType);
        ev.setSeverity(finalSeverity);
        ev.setActorUsername(maskedCaller);
        ev.setActorRole("IVR");
        ev.setSourceComponent(IVR_SECURITY_SOURCE);
        ev.setBlocked(blocked);
        ev.setCallerIdentifier(maskedCaller);
        ev.setCallSessionId(callSessionId);
        ev.setRequestedQuery(safeQuery);
        ev.setDetectedIntent(truncate(detectedIntent != null ? detectedIntent : normType, 64));
        ev.setDetectionReason(truncate(detectionReason != null ? detectionReason : "Unauthorized IVR query detected", 495));
        ev.setActionTaken(truncate(actionTaken != null ? actionTaken : "REFUSED", 32));
        ev.setRepeatCount(repeatCount);
        ev.setRiskScore(riskScore);
        ev.setCallerFlagged(callerFlagged);
        ev.setReviewStatus("OPEN");
        ev.setSummary(summary);
        ev.setDetails("session=" + callSessionId + " | repeat=" + repeatCount + " | riskScore=" + riskScore + " | flagged=" + callerFlagged);
        ev.setCreatedAt(LocalDateTime.now());

        SecurityEvent saved = securityEventRepository.save(ev);
        eventService.broadcast("SECURITY_EVENT", Map.of(
                "id", saved.getId(),
                "eventType", saved.getEventType(),
                "severity", saved.getSeverity(),
                "sourceComponent", saved.getSourceComponent(),
                "blocked", saved.isBlocked(),
                "callerFlagged", saved.isCallerFlagged(),
                "riskScore", saved.getRiskScore(),
                "summary", saved.getSummary()
        ));
        return saved;
    }

    private String sanitizeQueryForLog(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String s = PHONE_SCRUB.matcher(raw.trim()).replaceAll("[PHONE_REDACTED]");
        s = ABHA_SCRUB.matcher(s).replaceAll("[ABHA_REDACTED]");
        return truncate(s, 480);
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    public String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() ? auth.getName() : "anonymous";
    }

    public String currentRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities() == null) return "ANONYMOUS";
        return auth.getAuthorities().stream()
                .map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                .findFirst().orElse("ANONYMOUS");
    }

    public boolean isPrivilegedViewer() {
        String r = currentRole();
        return "SUPER_ADMIN".equals(r) || "HOSPITAL_ADMIN".equals(r);
    }
}
