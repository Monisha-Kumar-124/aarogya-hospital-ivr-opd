package com.hospital.ivr.controller;

import com.hospital.ivr.repository.AuditLogRepository;
import com.hospital.ivr.repository.OpdTokenRepository;
import com.hospital.ivr.service.AnalyticsService;
import com.hospital.ivr.service.AuditService;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/overview")
public class DashboardController {

    private final AnalyticsService analyticsService;
    private final OpdTokenRepository tokenRepository;
    private final AuditLogRepository auditLogRepository;
    private final AuditService auditService;

    public DashboardController(AnalyticsService analyticsService,
                               OpdTokenRepository tokenRepository,
                               AuditLogRepository auditLogRepository,
                               AuditService auditService) {
        this.analyticsService = analyticsService;
        this.tokenRepository = tokenRepository;
        this.auditLogRepository = auditLogRepository;
        this.auditService = auditService;
    }

    @GetMapping
    public Map<String, Object> getOverview() {
        String u = auditService.currentUsername();
        String r = auditService.currentRole();
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("kpis", analyticsService.executeTemplate("TODAY_OVERVIEW", 1, u, r, false).get("data"));
        resp.put("departmentLoad", analyticsService.executeTemplate("DEPARTMENT_LOAD", 30, u, r, false).get("series"));
        resp.put("tokenTrend", analyticsService.executeTemplate("DAILY_TOKEN_TREND", 30, u, r, false).get("series"));
        resp.put("ivrLanguages", analyticsService.executeTemplate("IVR_LANGUAGE_DISTRIBUTION", 30, u, r, false).get("series"));
        resp.put("queueStatus", analyticsService.executeTemplate("QUEUE_STATUS_BY_DEPARTMENT", 1, u, r, false).get("series"));

        List<Map<String, Object>> liveQueue = tokenRepository
                .findByBookingDateAndStatusInOrderByQueuePositionAsc(LocalDate.now(), List.of("BOOKED", "CHECKED_IN", "IN_CONSULTATION"))
                .stream().limit(15).map(t -> Map.<String, Object>of(
                        "id", t.getId(),
                        "tokenNumber", t.getTokenNumber(),
                        "patientName", t.getPatient().getFullName(),
                        "departmentCode", t.getDepartment().getCode(),
                        "departmentName", t.getDepartment().getName(),
                        "queuePosition", t.getQueuePosition(),
                        "status", t.getStatus(),
                        "bookingSource", t.getBookingSource()
                )).toList();
        resp.put("liveQueue", liveQueue);

        List<Map<String, Object>> recentActivity = auditLogRepository
                .searchLogs(null, null, PageRequest.of(0, 12))
                .getContent().stream().map(a -> Map.<String, Object>of(
                        "id", a.getId(),
                        "action", a.getAction(),
                        "actor", a.getActorUsername(),
                        "entityId", a.getEntityId() != null ? a.getEntityId() : "",
                        "details", a.getDetails() != null ? a.getDetails() : "",
                        "createdAt", a.getCreatedAt().toString()
                )).toList();
        resp.put("recentActivity", recentActivity);
        return resp;
    }
}
