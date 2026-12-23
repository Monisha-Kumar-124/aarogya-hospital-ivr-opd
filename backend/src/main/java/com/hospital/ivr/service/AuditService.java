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

@Service
public class AuditService {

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
        ev.setSummary(summary);
        ev.setDetails(details);
        ev.setCreatedAt(LocalDateTime.now());
        SecurityEvent saved = securityEventRepository.save(ev);
        eventService.broadcast("SECURITY_EVENT", Map.of(
                "id", saved.getId(),
                "eventType", saved.getEventType(),
                "severity", saved.getSeverity(),
                "blocked", saved.isBlocked(),
                "summary", saved.getSummary()
        ));
        return saved;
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
