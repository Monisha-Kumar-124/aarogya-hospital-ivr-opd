package com.hospital.ivr.service;

import com.hospital.ivr.repository.*;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/**
 * Strictly allow-listed read-only hospital analytics service.
 * The LLM never executes raw SQL; it selects from these validated templates only.
 */
@Service
public class AnalyticsService {

    public static final Set<String> ALLOWED_TEMPLATES = Set.of(
            "TODAY_OVERVIEW",
            "DAILY_TOKEN_TREND",
            "DEPARTMENT_LOAD",
            "WEEK_OVER_WEEK_COMPARISON",
            "CANCELLATIONS_BY_DEPARTMENT",
            "IVR_LANGUAGE_DISTRIBUTION",
            "IVR_CALL_STATS",
            "PATIENT_CATEGORY_DISTRIBUTION",
            "MONTHLY_PERFORMANCE_SUMMARY",
            "HOURLY_CALL_ACTIVITY",
            "QUEUE_STATUS_BY_DEPARTMENT"
    );

    private final PatientRepository patientRepository;
    private final OpdTokenRepository tokenRepository;
    private final IvrCallSessionRepository ivrRepository;
    private final DepartmentRepository departmentRepository;
    private final SecurityEventRepository securityEventRepository;
    private final RagAuditLogRepository ragAuditLogRepository;
    private final AuditService auditService;

    public AnalyticsService(PatientRepository patientRepository,
                            OpdTokenRepository tokenRepository,
                            IvrCallSessionRepository ivrRepository,
                            DepartmentRepository departmentRepository,
                            SecurityEventRepository securityEventRepository,
                            RagAuditLogRepository ragAuditLogRepository,
                            AuditService auditService) {
        this.patientRepository = patientRepository;
        this.tokenRepository = tokenRepository;
        this.ivrRepository = ivrRepository;
        this.departmentRepository = departmentRepository;
        this.securityEventRepository = securityEventRepository;
        this.ragAuditLogRepository = ragAuditLogRepository;
        this.auditService = auditService;
    }

    public Map<String, Object> executeTemplate(String templateName, Integer daysParam, String actor, String role) {
        String key = templateName == null ? "" : templateName.trim().toUpperCase();
        if (!ALLOWED_TEMPLATES.contains(key)) {
            throw new IllegalArgumentException("Analytics template not in allow-list: " + key);
        }
        int days = (daysParam != null && daysParam >= 1 && daysParam <= 180) ? daysParam : 30;
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(days - 1L);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("template", key);
        result.put("windowDays", days);
        result.put("asOfDate", today.toString());

        switch (key) {
            case "TODAY_OVERVIEW" -> {
                LocalDateTime sod = today.atStartOfDay();
                LocalDateTime eod = today.atTime(LocalTime.MAX);
                long totalPatients = patientRepository.count();
                long newToday = patientRepository.countByRegisteredAtBetween(sod, eod);
                long todayTokens = tokenRepository.countByBookingDate(today);
                long todayCancelled = tokenRepository.countByBookingDateAndStatus(today, "CANCELLED");
                long todayCompleted = tokenRepository.countByBookingDateAndStatus(today, "COMPLETED");
                long activeQueue = tokenRepository.countByBookingDateAndStatus(today, "BOOKED")
                        + tokenRepository.countByBookingDateAndStatus(today, "CHECKED_IN")
                        + tokenRepository.countByBookingDateAndStatus(today, "IN_CONSULTATION");
                long activeCalls = ivrRepository.countByCallStatus("ACTIVE");
                long completedCalls = ivrRepository.countByCallStatus("COMPLETED");
                long failedCalls = ivrRepository.countByCallStatus("FAILED");
                result.put("data", Map.ofEntries(
                        Map.entry("totalPatients", totalPatients),
                        Map.entry("newRegistrationsToday", newToday),
                        Map.entry("todayOpdBookings", todayTokens),
                        Map.entry("todayGeneratedTokens", todayTokens),
                        Map.entry("todayCompletedTokens", todayCompleted),
                        Map.entry("todayCancelledTokens", todayCancelled),
                        Map.entry("activeQueueCount", activeQueue),
                        Map.entry("activeIvrCalls", activeCalls),
                        Map.entry("completedIvrCalls", completedCalls),
                        Map.entry("failedIvrCalls", failedCalls),
                        Map.entry("abhaLinkedPatients", patientRepository.countByAbhaLinkedTrue()),
                        Map.entry("verifiedPatients", patientRepository.countByMobileVerifiedTrue()),
                        Map.entry("securityEventsBlocked", securityEventRepository.countByBlockedTrue()),
                        Map.entry("ragQueriesFlagged", ragAuditLogRepository.countBySecurityFlaggedTrue())
                ));
            }
            case "DAILY_TOKEN_TREND" -> {
                List<Map<String, Object>> rows = tokenRepository.dailyTokenTrend(start, today).stream().map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", r[0].toString());
                    m.put("bookings", ((Number) r[1]).longValue());
                    m.put("cancellations", ((Number) r[2]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
            case "DEPARTMENT_LOAD" -> {
                List<Map<String, Object>> rows = tokenRepository.countDepartmentLoad(start, today).stream().map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("code", String.valueOf(r[0]));
                    m.put("label", String.valueOf(r[1]));
                    m.put("value", ((Number) r[2]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
            case "WEEK_OVER_WEEK_COMPARISON" -> {
                LocalDate thisWeekStart = today.minusDays(6);
                LocalDate lastWeekStart = today.minusDays(13);
                LocalDate lastWeekEnd = today.minusDays(7);
                long thisWeek = tokenRepository.countByBookingDateBetween(thisWeekStart, today);
                long lastWeek = tokenRepository.countByBookingDateBetween(lastWeekStart, lastWeekEnd);
                double pct = lastWeek == 0 ? 0.0 : Math.round(((thisWeek - lastWeek) * 1000.0) / lastWeek) / 10.0;
                result.put("data", Map.of("thisWeekBookings", thisWeek, "lastWeekBookings", lastWeek, "changePercent", pct));
                result.put("series", List.of(
                        Map.of("label", "Previous 7 Days", "value", lastWeek),
                        Map.of("label", "Current 7 Days", "value", thisWeek)
                ));
            }
            case "CANCELLATIONS_BY_DEPARTMENT" -> {
                List<Map<String, Object>> rows = tokenRepository.cancellationsByDepartment(start, today).stream().map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", String.valueOf(r[0]));
                    m.put("value", ((Number) r[1]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
            case "IVR_LANGUAGE_DISTRIBUTION" -> {
                List<Map<String, Object>> rows = ivrRepository.countByLanguage().stream().map(r -> {
                    String raw = String.valueOf(r[0]);
                    String friendly = switch (raw) {
                        case "en" -> "English";
                        case "ta" -> "Tamil";
                        case "en-ta" -> "English-Tamil";
                        default -> raw;
                    };
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("code", raw);
                    m.put("label", friendly);
                    m.put("value", ((Number) r[1]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
            case "IVR_CALL_STATS" -> {
                Map<String, Long> byStatus = new LinkedHashMap<>();
                for (Object[] r : ivrRepository.countByStatus()) {
                    byStatus.put(String.valueOf(r[0]), ((Number) r[1]).longValue());
                }
                result.put("data", Map.of(
                        "totalCalls", ivrRepository.count(),
                        "byStatus", byStatus,
                        "averageDurationSeconds", Math.round(Optional.ofNullable(ivrRepository.averageDurationSeconds()).orElse(0.0))
                ));
                result.put("series", byStatus.entrySet().stream()
                        .map(e -> Map.<String, Object>of("label", e.getKey(), "value", e.getValue())).toList());
            }
            case "PATIENT_CATEGORY_DISTRIBUTION" -> {
                List<Map<String, Object>> rows = patientRepository.countByCategory().stream().map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", String.valueOf(r[0]));
                    m.put("value", ((Number) r[1]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
            case "MONTHLY_PERFORMANCE_SUMMARY" -> {
                List<Map<String, Object>> months = new ArrayList<>();
                for (int i = 2; i >= 0; i--) {
                    LocalDate ms = today.minusMonths(i).withDayOfMonth(1);
                    LocalDate me = (i == 0) ? today : ms.plusMonths(1).minusDays(1);
                    long cnt = tokenRepository.countByBookingDateBetween(ms, me);
                    months.add(Map.of("label", ms.getMonth().toString().substring(0, 3) + " " + ms.getYear(), "value", cnt));
                }
                result.put("series", months);
                result.put("data", Map.of(
                        "totalPatients", patientRepository.count(),
                        "activeDepartments", departmentRepository.findByActiveTrueOrderByNameAsc().size(),
                        "totalTokensWindow", tokenRepository.countByBookingDateBetween(today.minusDays(89), today)
                ));
            }
            case "HOURLY_CALL_ACTIVITY" -> {
                List<Map<String, Object>> rows = ivrRepository.countByHour().stream().map(r -> {
                    int h = ((Number) r[0]).intValue();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", String.format("%02d:00", h));
                    m.put("value", ((Number) r[1]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
            case "QUEUE_STATUS_BY_DEPARTMENT" -> {
                List<Map<String, Object>> rows = tokenRepository.queueStatusByDepartment(today).stream().map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("code", String.valueOf(r[0]));
                    m.put("label", String.valueOf(r[1]));
                    m.put("waiting", ((Number) r[2]).longValue());
                    m.put("inConsultation", ((Number) r[3]).longValue());
                    m.put("completed", ((Number) r[4]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
        }

        auditService.logActionAs(actor, role, "ANALYTICS_QUERY", "ANALYTICS", key, "days=" + days);
        return result;
    }
}
