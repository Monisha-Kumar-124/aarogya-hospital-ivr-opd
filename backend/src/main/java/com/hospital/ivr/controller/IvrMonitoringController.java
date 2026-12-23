package com.hospital.ivr.controller;

import com.hospital.ivr.repository.IvrCallSessionRepository;
import com.hospital.ivr.service.IvrService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/ivr")
public class IvrMonitoringController {

    private final IvrCallSessionRepository sessionRepository;
    private final IvrService ivrService;

    public IvrMonitoringController(IvrCallSessionRepository sessionRepository, IvrService ivrService) {
        this.sessionRepository = sessionRepository;
        this.ivrService = ivrService;
    }

    @GetMapping("/sessions")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST','SECURITY_AUDITOR')")
    public Page<Map<String, Object>> listSessions(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String language,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return sessionRepository.searchSessions(status, language, PageRequest.of(page, Math.min(size, 100)))
                .map(ivrService::sessionSummaryDto);
    }

    @GetMapping("/sessions/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','SECURITY_AUDITOR')")
    public Map<String, Object> getTranscript(@PathVariable Long id) {
        return ivrService.getSessionWithTranscript(id);
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST','SECURITY_AUDITOR')")
    public Map<String, Object> stats() {
        return Map.of(
                "total", sessionRepository.count(),
                "active", sessionRepository.countByCallStatus("ACTIVE"),
                "completed", sessionRepository.countByCallStatus("COMPLETED"),
                "failed", sessionRepository.countByCallStatus("FAILED"),
                "abandoned", sessionRepository.countByCallStatus("ABANDONED"),
                "averageDurationSeconds", Math.round(sessionRepository.averageDurationSeconds() != null ? sessionRepository.averageDurationSeconds() : 0.0)
        );
    }
}
