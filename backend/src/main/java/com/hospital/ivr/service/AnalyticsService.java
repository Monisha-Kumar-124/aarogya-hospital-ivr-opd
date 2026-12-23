package com.hospital.ivr.service;

import com.hospital.ivr.entity.Department;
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
            "QUEUE_STATUS_BY_DEPARTMENT",
            "DOCTOR_WORKLOAD",
            "BOOKING_SOURCE_DISTRIBUTION",
            "TOKEN_STATUS_SUMMARY",
            "DEPARTMENT_CAPACITY_UTILIZATION"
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
        return executeTemplate(templateName, daysParam, actor, role, true);
    }

    public Map<String, Object> executeTemplate(String templateName, Integer daysParam, String actor, String role, boolean recordAudit) {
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
                long totalBookings = 0;
                long totalCancelled = 0;
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Object[] r : tokenRepository.dailyTokenTrend(start, today)) {
                    long total = ((Number) r[1]).longValue();
                    long cancelled = ((Number) r[2]).longValue();
                    long active = Math.max(0L, total - cancelled);
                    totalBookings += total;
                    totalCancelled += cancelled;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", r[0].toString());
                    m.put("bookings", total);
                    m.put("activeBookings", active);
                    m.put("cancellations", cancelled);
                    rows.add(m);
                }
                result.put("series", rows);
                result.put("data", Map.of(
                        "totalBookings", totalBookings,
                        "activeBookings", Math.max(0L, totalBookings - totalCancelled),
                        "totalCancellations", totalCancelled,
                        "cancellationRatePct", totalBookings == 0 ? 0.0 : Math.round((totalCancelled * 1000.0) / totalBookings) / 10.0
                ));
            }
            case "DEPARTMENT_LOAD" -> {
                long total = 0;
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Object[] r : tokenRepository.countDepartmentLoad(start, today)) {
                    long val = ((Number) r[2]).longValue();
                    total += val;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("code", String.valueOf(r[0]));
                    m.put("label", String.valueOf(r[1]));
                    m.put("value", val);
                    rows.add(m);
                }
                result.put("series", rows);
                result.put("data", Map.of("totalNonCancelledTokens", total, "departmentCount", rows.size()));
            }
            case "WEEK_OVER_WEEK_COMPARISON" -> {
                LocalDate thisWeekStart = today.minusDays(6);
                LocalDate lastWeekStart = today.minusDays(13);
                LocalDate lastWeekEnd = today.minusDays(7);
                long thisWeek = tokenRepository.countByBookingDateBetween(thisWeekStart, today);
                long lastWeek = tokenRepository.countByBookingDateBetween(lastWeekStart, lastWeekEnd);
                double pct = lastWeek == 0 ? 0.0 : Math.round(((thisWeek - lastWeek) * 1000.0) / lastWeek) / 10.0;
                result.put("data", Map.of(
                        "thisWeekBookings", thisWeek,
                        "lastWeekBookings", lastWeek,
                        "changePercent", pct,
                        "difference", thisWeek - lastWeek
                ));
                result.put("series", List.of(
                        Map.of("label", "Previous 7 Days", "value", lastWeek),
                        Map.of("label", "Current 7 Days", "value", thisWeek)
                ));
            }
            case "CANCELLATIONS_BY_DEPARTMENT" -> {
                long total = 0;
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Object[] r : tokenRepository.cancellationsByDepartment(start, today)) {
                    long val = ((Number) r[1]).longValue();
                    total += val;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", String.valueOf(r[0]));
                    m.put("value", val);
                    rows.add(m);
                }
                result.put("series", rows);
                result.put("data", Map.of("totalCancellations", total));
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
                List<Map<String, Object>> series = new ArrayList<>();
                for (Object[] r : ivrRepository.countByStatus()) {
                    String raw = String.valueOf(r[0]);
                    long cnt = ((Number) r[1]).longValue();
                    String friendly = friendlyLabel(raw);
                    byStatus.put(friendly, cnt);
                    series.add(Map.of("label", friendly, "value", cnt));
                }
                result.put("data", Map.of(
                        "totalCalls", ivrRepository.count(),
                        "byStatus", byStatus,
                        "averageDurationSeconds", Math.round(Optional.ofNullable(ivrRepository.averageDurationSeconds()).orElse(0.0))
                ));
                result.put("series", series);
            }
            case "PATIENT_CATEGORY_DISTRIBUTION" -> {
                List<Map<String, Object>> rows = patientRepository.countByCategory().stream().map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", friendlyLabel(String.valueOf(r[0])));
                    m.put("value", ((Number) r[1]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
            case "MONTHLY_PERFORMANCE_SUMMARY" -> {
                List<Map<String, Object>> months = new ArrayList<>();
                long total = 0;
                for (int i = 2; i >= 0; i--) {
                    LocalDate ms = today.minusMonths(i).withDayOfMonth(1);
                    LocalDate me = (i == 0) ? today : ms.plusMonths(1).minusDays(1);
                    long cnt = tokenRepository.countByBookingDateBetween(ms, me);
                    total += cnt;
                    months.add(Map.of("label", ms.getMonth().toString().substring(0, 3) + " " + ms.getYear(), "value", cnt));
                }
                result.put("series", months);
                result.put("data", Map.of(
                        "totalPatients", patientRepository.count(),
                        "activeDepartments", departmentRepository.findByActiveTrueOrderByNameAsc().size(),
                        "totalTokensWindow", total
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
            case "DOCTOR_WORKLOAD" -> {
                List<Map<String, Object>> rows = tokenRepository.doctorWorkload(start, today).stream().limit(12).map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", String.valueOf(r[0]));
                    m.put("department", String.valueOf(r[1]));
                    m.put("available", Boolean.TRUE.equals(r[2]));
                    m.put("value", ((Number) r[3]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
            case "BOOKING_SOURCE_DISTRIBUTION" -> {
                List<Map<String, Object>> rows = tokenRepository.countByBookingSource(start, today).stream().map(r -> {
                    String raw = String.valueOf(r[0]);
                    String friendly = switch (raw.toUpperCase()) {
                        case "IVR" -> "IVR Helpline";
                        case "ADMIN" -> "Front Desk";
                        case "WALK_IN" -> "Walk-In";
                        case "WEB" -> "Web Portal";
                        default -> friendlyLabel(raw);
                    };
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", friendly);
                    m.put("value", ((Number) r[1]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
            case "TOKEN_STATUS_SUMMARY" -> {
                List<Map<String, Object>> rows = tokenRepository.countByStatusWindow(start, today).stream().map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", friendlyLabel(String.valueOf(r[0])));
                    m.put("value", ((Number) r[1]).longValue());
                    return m;
                }).toList();
                result.put("series", rows);
            }
            case "DEPARTMENT_CAPACITY_UTILIZATION" -> {
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Department d : departmentRepository.findByActiveTrueOrderByNameAsc()) {
                    long booked = tokenRepository.countByBookingDateAndDepartmentIdAndStatusNot(today, d.getId(), "CANCELLED");
                    int cap = Math.max(1, d.getDailyCapacity());
                    double pct = Math.round((booked * 1000.0) / cap) / 10.0;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("code", d.getCode());
                    m.put("label", d.getName());
                    m.put("booked", booked);
                    m.put("capacity", d.getDailyCapacity());
                    m.put("remaining", Math.max(0L, d.getDailyCapacity() - booked));
                    m.put("value", pct);
                    rows.add(m);
                }
                rows.sort((a, b) -> Double.compare(((Number) b.get("value")).doubleValue(), ((Number) a.get("value")).doubleValue()));
                result.put("series", rows);
            }
        }

        if (recordAudit) {
            auditService.logActionAs(actor, role, "ANALYTICS_QUERY", "ANALYTICS", key, "days=" + days);
        }
        return result;
    }

    private String friendlyLabel(String raw) {
        if (raw == null || raw.isBlank()) return "Unknown";
        return switch (raw.toUpperCase()) {
            case "SENIOR_CITIZEN" -> "Senior Citizen";
            case "EMERGENCY_FOLLOWUP" -> "Emergency Follow-up";
            case "PREGNANT" -> "Maternity";
            case "IN_CONSULTATION" -> "In Consultation";
            case "CHECKED_IN" -> "Checked In";
            case "NO_SHOW" -> "No Show";
            default -> {
                String[] parts = raw.toLowerCase().split("_");
                StringBuilder sb = new StringBuilder();
                for (String p : parts) {
                    if (p.isEmpty()) continue;
                    if (sb.length() > 0) sb.append(' ');
                    sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
                }
                yield sb.toString();
            }
        };
    }
}
