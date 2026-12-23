package com.hospital.ivr.service;

import com.hospital.ivr.entity.Patient;
import com.hospital.ivr.exception.NotFoundException;
import com.hospital.ivr.repository.OpdTokenRepository;
import com.hospital.ivr.repository.PatientRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Service
public class PatientService {

    private final PatientRepository patientRepository;
    private final OpdTokenRepository tokenRepository;
    private final AuditService auditService;
    private final SmsService smsService;
    private final RealtimeEventService eventService;

    public PatientService(PatientRepository patientRepository,
                          OpdTokenRepository tokenRepository,
                          AuditService auditService,
                          SmsService smsService,
                          RealtimeEventService eventService) {
        this.patientRepository = patientRepository;
        this.tokenRepository = tokenRepository;
        this.auditService = auditService;
        this.smsService = smsService;
        this.eventService = eventService;
    }

    public static String maskMobile(String mobile) {
        if (mobile == null || mobile.isBlank()) return "Not Provided";
        String digits = mobile.replaceAll("[^0-9]", "");
        if (digits.length() < 4) return "****";
        return "+91-900**-**" + digits.substring(digits.length() - 3);
    }

    public static String normalizeMobile(String raw) {
        if (raw == null) return null;
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.isBlank()) return null;
        if (digits.length() == 10) {
            return "+91-" + digits.substring(0, 5) + "-" + digits.substring(5);
        }
        if (digits.length() == 12 && digits.startsWith("91")) {
            return "+91-" + digits.substring(2, 7) + "-" + digits.substring(7);
        }
        return raw.trim();
    }

    public Page<Map<String, Object>> search(String search, String status, String category, Boolean abhaLinked, Pageable pageable) {
        boolean unmasked = auditService.isPrivilegedViewer();
        return patientRepository.searchPatients(search, status, category, abhaLinked, pageable)
                .map(p -> toDto(p, unmasked));
    }

    public Map<String, Object> getDetails(Long id) {
        Patient p = patientRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Patient not found: " + id));
        boolean unmasked = auditService.isPrivilegedViewer();
        Map<String, Object> dto = new LinkedHashMap<>(toDto(p, unmasked));
        List<Map<String, Object>> history = tokenRepository.findByPatientIdOrderByBookedAtDesc(p.getId()).stream()
                .map(t -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", t.getId());
                    m.put("tokenNumber", t.getTokenNumber());
                    m.put("departmentCode", t.getDepartment().getCode());
                    m.put("departmentName", t.getDepartment().getName());
                    m.put("doctorName", t.getDoctor() != null ? t.getDoctor().getFullName() : "Assigned");
                    m.put("bookingDate", t.getBookingDate().toString());
                    m.put("queuePosition", t.getQueuePosition());
                    m.put("status", t.getStatus());
                    m.put("bookingSource", t.getBookingSource());
                    return m;
                }).toList();
        dto.put("tokenHistory", history);
        return dto;
    }

    public Map<String, Object> lookupByMobile(String rawMobile, boolean includeFullDetails) {
        String mobile = normalizeMobile(rawMobile);
        if (mobile == null || mobile.isBlank()) {
            return Map.of("matchType", "MISSING_CALLER_ID", "count", 0, "candidates", List.of());
        }
        List<Patient> matches = patientRepository.findByMobileNumber(mobile);
        if (matches.isEmpty()) {
            matches = patientRepository.findByPreviousMobile(mobile);
        }
        if (matches.isEmpty()) {
            return Map.of("matchType", "NOT_FOUND", "normalizedMobile", mobile, "count", 0, "candidates", List.of());
        }
        String matchType = matches.size() == 1 ? "SINGLE" : "SHARED_MOBILE";
        List<Map<String, Object>> candidates = matches.stream().map(p -> {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("id", p.getId());
            c.put("patientCode", p.getPatientCode());
            // Never expose full PII before OTP verification
            c.put("displayHint", includeFullDetails ? p.getFullName() : maskName(p.getFullName()));
            c.put("age", includeFullDetails ? p.getAge() : null);
            c.put("abhaLinked", includeFullDetails ? p.isAbhaLinked() : null);
            c.put("preferredLanguage", p.getPreferredLanguage());
            return c;
        }).toList();
        return Map.of("matchType", matchType, "normalizedMobile", mobile, "count", matches.size(), "candidates", candidates);
    }

    @Transactional
    public Patient registerPatient(Map<String, Object> req, String actor, String role, String callSid) {
        String fullName = String.valueOf(req.getOrDefault("fullName", "")).trim();
        if (fullName.isEmpty()) {
            throw new IllegalArgumentException("fullName is required");
        }
        int age = Integer.parseInt(String.valueOf(req.getOrDefault("age", 30)));
        if (age < 0 || age > 125) {
            throw new IllegalArgumentException("age must be between 0 and 125");
        }
        String gender = String.valueOf(req.getOrDefault("gender", "OTHER")).toUpperCase();
        String mobile = normalizeMobile(req.get("mobileNumber") != null ? String.valueOf(req.get("mobileNumber")) : null);
        boolean abhaLinked = Boolean.parseBoolean(String.valueOf(req.getOrDefault("abhaLinked", false)));
        String abhaId = req.get("abhaId") != null ? String.valueOf(req.get("abhaId")).trim() : null;
        if (abhaId != null && !abhaId.isEmpty() && !abhaId.startsWith("DEMO-ABHA-")) {
            throw new IllegalArgumentException("Demo environment only accepts placeholder ABHA IDs starting with DEMO-ABHA-");
        }

        // Duplicate detection warning flag
        String regStatus = "ACTIVE";
        String edgeTag = "NEW_REGISTRATION";
        if (mobile != null) {
            List<Patient> existing = patientRepository.findByMobileNumber(mobile);
            boolean duplicate = existing.stream().anyMatch(e -> e.getFullName().equalsIgnoreCase(fullName) && e.getAge() == age);
            if (duplicate) {
                regStatus = "DUPLICATE_FLAGGED";
                edgeTag = "DUPLICATE_ATTEMPT";
            } else if (!existing.isEmpty()) {
                edgeTag = "SHARED_MOBILE";
            }
        } else {
            regStatus = "PENDING_VERIFICATION";
            edgeTag = "MISSING_CALLER_ID";
        }

        long seq = patientRepository.count() + 1;
        String patientCode = String.format("PAT-2026-%04d", seq);
        while (patientRepository.findByPatientCode(patientCode).isPresent()) {
            seq++;
            patientCode = String.format("PAT-2026-%04d", seq);
        }

        Patient p = new Patient();
        p.setPatientCode(patientCode);
        p.setFullName(fullName);
        p.setAge(age);
        p.setGender(gender);
        p.setMobileNumber(mobile);
        p.setMobileVerified(Boolean.parseBoolean(String.valueOf(req.getOrDefault("mobileVerified", false))));
        p.setRegistrationStatus(regStatus);
        p.setAbhaLinked(abhaLinked && abhaId != null && !abhaId.isEmpty());
        p.setAbhaId(p.isAbhaLinked() ? abhaId : null);
        p.setPatientCategory(String.valueOf(req.getOrDefault("patientCategory", age >= 60 ? "SENIOR_CITIZEN" : (age < 13 ? "PEDIATRIC" : "GENERAL"))));
        p.setPreferredLanguage(String.valueOf(req.getOrDefault("preferredLanguage", "en")));
        p.setCity(req.get("city") != null ? String.valueOf(req.get("city")) : null);
        p.setBloodGroup(req.get("bloodGroup") != null ? String.valueOf(req.get("bloodGroup")) : null);
        p.setAddress(req.get("address") != null ? String.valueOf(req.get("address")) : null);
        p.setEdgeCaseTag(edgeTag);
        p.setRegisteredAt(LocalDateTime.now());

        Patient saved = patientRepository.save(p);
        auditService.logActionAs(actor, role, "PATIENT_REGISTERED", "PATIENT", saved.getPatientCode(),
                "Registered patient " + saved.getFullName() + " (status=" + saved.getRegistrationStatus() + ")");
        if (mobile != null) {
            smsService.sendRegistrationConfirmation(mobile, saved.getPatientCode(), saved.getFullName(), callSid);
        }
        eventService.broadcast("PATIENT_REGISTERED", Map.of(
                "id", saved.getId(),
                "patientCode", saved.getPatientCode(),
                "registrationStatus", saved.getRegistrationStatus()
        ));
        return saved;
    }

    public Map<String, Object> toDto(Patient p, boolean unmasked) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("patientCode", p.getPatientCode());
        m.put("fullName", p.getFullName());
        m.put("age", p.getAge());
        m.put("gender", p.getGender());
        m.put("mobileNumber", unmasked ? (p.getMobileNumber() != null ? p.getMobileNumber() : "Not Provided") : maskMobile(p.getMobileNumber()));
        m.put("mobileMasked", maskMobile(p.getMobileNumber()));
        m.put("mobileVerified", p.isMobileVerified());
        m.put("registrationStatus", p.getRegistrationStatus());
        m.put("abhaLinked", p.isAbhaLinked());
        m.put("abhaId", p.getAbhaId());
        m.put("patientCategory", p.getPatientCategory());
        m.put("preferredLanguage", p.getPreferredLanguage());
        m.put("city", p.getCity());
        m.put("bloodGroup", p.getBloodGroup());
        m.put("address", unmasked ? p.getAddress() : (p.getCity() != null ? p.getCity() : ""));
        m.put("edgeCaseTag", p.getEdgeCaseTag());
        m.put("registeredAt", p.getRegisteredAt().toString());
        return m;
    }

    private String maskName(String name) {
        if (name == null || name.isBlank()) return "Patient";
        String[] parts = name.trim().split("\\s+");
        String first = parts[0];
        String maskedFirst = first.length() <= 2 ? first.charAt(0) + "*" : first.substring(0, 2) + "***";
        if (parts.length == 1) return maskedFirst;
        return maskedFirst + " " + parts[parts.length - 1].charAt(0) + ".";
    }
}
