package com.hospital.ivr.controller;

import com.hospital.ivr.repository.RagAuditLogRepository;
import com.hospital.ivr.service.AiClientService;
import com.hospital.ivr.service.AuditService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/rag")
public class RagController {

    private final RagAuditLogRepository ragAuditLogRepository;
    private final AiClientService aiClientService;
    private final AuditService auditService;

    public RagController(RagAuditLogRepository ragAuditLogRepository,
                         AiClientService aiClientService,
                         AuditService auditService) {
        this.ragAuditLogRepository = ragAuditLogRepository;
        this.aiClientService = aiClientService;
        this.auditService = auditService;
    }

    @GetMapping("/documents")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR')")
    public Map<String, Object> listDocuments() {
        try {
            return aiClientService.ragDocuments(auditService.currentRole());
        } catch (Exception e) {
            return Map.of("documents", java.util.List.of(), "error", "AI service unavailable: " + e.getMessage());
        }
    }

    @PostMapping("/ingest")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> reindex(@RequestBody(required = false) Map<String, Object> req) {
        boolean includeSec = req != null && Boolean.parseBoolean(String.valueOf(req.getOrDefault("includeSecurityTests", false)));
        Map<String, Object> res = aiClientService.ragIngest(includeSec);
        auditService.logAction("RAG_REINDEX", "KNOWLEDGE_BASE", "hospital_kb", "Triggered KB re-index: " + res);
        return res;
    }

    @GetMapping("/logs")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR')")
    public Page<?> queryLogs(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return ragAuditLogRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(page, Math.min(size, 100)));
    }
}
