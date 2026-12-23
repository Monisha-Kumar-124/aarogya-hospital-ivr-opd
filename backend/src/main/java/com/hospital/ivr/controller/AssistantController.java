package com.hospital.ivr.controller;

import com.hospital.ivr.service.AiClientService;
import com.hospital.ivr.service.AuditService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final AiClientService aiClientService;
    private final AuditService auditService;

    public AssistantController(AiClientService aiClientService, AuditService auditService) {
        this.aiClientService = aiClientService;
        this.auditService = auditService;
    }

    @PostMapping("/chat")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST','SECURITY_AUDITOR')")
    public Map<String, Object> chat(@RequestBody Map<String, Object> req) {
        String username = auditService.currentUsername();
        // Always derive role from verified JWT, NEVER from client request body
        String role = auditService.currentRole();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", String.valueOf(req.getOrDefault("message", "")));
        payload.put("conversation_id", String.valueOf(req.getOrDefault("conversationId", "default-" + username)));
        payload.put("username", username);
        payload.put("role", role);
        auditService.logAction("ASSISTANT_QUERY", "AI_ASSISTANT", String.valueOf(payload.get("conversation_id")),
                "Asked AI Admin Assistant");
        return aiClientService.chatAssistant(payload, username, role);
    }
}
