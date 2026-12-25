package com.hospital.ivr.service;

import com.hospital.ivr.entity.*;
import com.hospital.ivr.exception.DuplicateBookingException;
import com.hospital.ivr.exception.NotFoundException;
import com.hospital.ivr.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class IvrService {

    private static final Logger log = LoggerFactory.getLogger(IvrService.class);
    private static final List<String> ACTIVE_TOKEN_STATUSES = List.of("BOOKED", "CHECKED_IN", "IN_CONSULTATION");

    private final IvrCallSessionRepository sessionRepository;
    private final IvrTranscriptTurnRepository turnRepository;
    private final DepartmentRepository departmentRepository;
    private final DoctorRepository doctorRepository;
    private final OpdSessionRepository opdSessionRepository;
    private final PatientRepository patientRepository;
    private final OpdTokenRepository tokenRepository;
    private final SmsLogRepository smsLogRepository;
    private final PatientService patientService;
    private final TokenService tokenService;
    private final SmsService smsService;
    private final AiClientService aiClientService;
    private final AuditService auditService;
    private final RealtimeEventService eventService;

    // Lightweight in-memory TTL caches to eliminate repeated N+1 queries on every IVR turn
    private volatile List<Map<String, Object>> cachedDepts = List.of();
    private volatile long deptsCachedAtMs = 0L;
    private volatile LocalDate deptsCachedDate = null;
    private static final long DEPT_CACHE_TTL_MS = 15_000L;

    private volatile List<Map<String, Object>> cachedDoctors = List.of();
    private volatile long doctorsCachedAtMs = 0L;
    private static final long DOCTOR_CACHE_TTL_MS = 60_000L;

    public IvrService(IvrCallSessionRepository sessionRepository,
                      IvrTranscriptTurnRepository turnRepository,
                      DepartmentRepository departmentRepository,
                      DoctorRepository doctorRepository,
                      OpdSessionRepository opdSessionRepository,
                      PatientRepository patientRepository,
                      OpdTokenRepository tokenRepository,
                      SmsLogRepository smsLogRepository,
                      PatientService patientService,
                      TokenService tokenService,
                      SmsService smsService,
                      AiClientService aiClientService,
                      AuditService auditService,
                      RealtimeEventService eventService) {
        this.sessionRepository = sessionRepository;
        this.turnRepository = turnRepository;
        this.departmentRepository = departmentRepository;
        this.doctorRepository = doctorRepository;
        this.opdSessionRepository = opdSessionRepository;
        this.patientRepository = patientRepository;
        this.tokenRepository = tokenRepository;
        this.smsLogRepository = smsLogRepository;
        this.patientService = patientService;
        this.tokenService = tokenService;
        this.smsService = smsService;
        this.aiClientService = aiClientService;
        this.auditService = auditService;
        this.eventService = eventService;
    }

    private void invalidateDeptCache() {
        deptsCachedAtMs = 0L;
    }

    @Transactional
    public Map<String, Object> startCall(String callerMobile, String initialLanguage) {
        long tStart = System.nanoTime();
        String normalized = PatientService.normalizeMobile(callerMobile);
        String callSid = "SIM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String lang = (initialLanguage != null && List.of("en", "ta", "en-ta").contains(initialLanguage)) ? initialLanguage : "en";

        // Identify caller directly without OTP verification
        List<Patient> matched = (normalized != null && !normalized.isBlank())
                ? patientRepository.findByMobileNumber(normalized)
                : List.of();
        Patient linkedPatient = matched.isEmpty() ? null : matched.get(0);
        boolean abhaLinked = linkedPatient != null && linkedPatient.isAbhaLinked();
        List<Map<String, Object>> activeTokensToday = linkedPatient != null ? getActiveTokensToday(linkedPatient.getId()) : List.of();

        IvrCallSession session = new IvrCallSession();
        session.setCallSid(callSid);
        session.setCallerMobile(normalized);
        session.setPatient(linkedPatient);
        session.setSelectedLanguage(lang);
        session.setCurrentStage("RECEPTION_ASSIST");
        session.setCallStatus("ACTIVE");
        session.setVerified(linkedPatient != null);
        session.setStartedAt(LocalDateTime.now());
        IvrCallSession saved = sessionRepository.save(session);

        String greeting = buildGreeting(linkedPatient, abhaLinked, activeTokensToday, lang);

        addTurn(saved, "IVR", lang, "RECEPTION_ASSIST", "GREETING", greeting);
        eventService.broadcast("IVR_CALL_UPDATED", sessionSummaryDto(saved));

        Map<String, Object> lookup = patientService.lookupByMobile(normalized, linkedPatient != null);
        long tTts = System.nanoTime();
        Map<String, Object> audio = safeTts(greeting, lang);
        long ttsMs = (System.nanoTime() - tTts) / 1_000_000L;
        long totalMs = (System.nanoTime() - tStart) / 1_000_000L;

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("callSid", callSid);
        resp.put("sessionId", saved.getId());
        resp.put("callerMobile", normalized != null ? normalized : "Private Number");
        resp.put("selectedLanguage", lang);
        resp.put("stage", saved.getCurrentStage());
        resp.put("lookupMatchType", lookup.get("matchType"));
        resp.put("patientLinked", linkedPatient != null);
        resp.put("patientName", linkedPatient != null ? linkedPatient.getFullName() : null);
        resp.put("patientCode", linkedPatient != null ? linkedPatient.getPatientCode() : null);
        resp.put("abhaLinked", abhaLinked);
        resp.put("activeTodayTokens", activeTokensToday);
        resp.put("greeting", greeting);
        resp.put("departments", listLiveDepartments());
        resp.put("doctors", listLiveDoctors());
        resp.put("audio", audio);
        resp.put("timingsMs", Map.of("ttsMs", ttsMs, "backendTotalMs", totalMs));
        return resp;
    }

    private String buildGreeting(Patient linkedPatient, boolean abhaLinked, List<Map<String, Object>> activeTokensToday, String lang) {
        if (linkedPatient == null) {
            return localized(lang,
                    "Hello, thank you for calling Aarogya Hospital. I am Ananya at reception. Ask about hospital hours, doctors, or queues, or say a department to book an OPD token.",
                    "வணக்கம், ஆரோக்கியா மருத்துவமனையில் இருந்து அனன்யா பேசுகிறேன். மருத்துவர் இருப்பு, நேரங்கள் பற்றி கேட்கலாம் அல்லது ஓபிடி டோக்கன் பதிவு செய்யலாம்.",
                    "Vanakkam! Aarogya Hospital reception-la irundhu Ananya pesuren. Doctors, timings, queue pathi kekalam illa OPD token book pannalam.");
        }
        String name = linkedPatient.getFullName();
        if (!activeTokensToday.isEmpty()) {
            Map<String, Object> t = activeTokensToday.get(0);
            String abhaTag = abhaLinked ? " Your ABHA profile is linked." : "";
            String tokNum = String.valueOf(t.get("tokenNumber"));
            String deptName = String.valueOf(t.get("departmentName"));
            return localized(lang,
                    "Hello " + name + ", I am Ananya at Aarogya Hospital." + abhaTag + " I see your active token " + tokNum + " for " + deptName + " today. How can I help?",
                    "வணக்கம் " + name + ", அனன்யா பேசுகிறேன். இன்று " + deptName + " பிரிவில் உங்கள் டோக்கன் " + tokNum + " உள்ளது. எப்படி உதவலாம்?",
                    "Vanakkam " + name + "! Ananya pesuren. Today " + deptName + "-la unga token " + tokNum + " iruku. Enna help venum?");
        }
        if (abhaLinked) {
            return localized(lang,
                    "Hello " + name + ", welcome back to Aarogya Hospital. I am Ananya, and your ABHA profile is linked. How can I help you today?",
                    "வணக்கம் " + name + ", ஆரோக்கியா மருத்துவமனைக்கு மீண்டும் வருக. உங்கள் ABHA சுயவிவரம் இணைக்கப்பட்டுள்ளது. இன்று எப்படி உதவலாம்?",
                    "Vanakkam " + name + "! Welcome back. Unga ABHA profile link-aa iruku. Enna help venum?");
        }
        return localized(lang,
                "Hello " + name + ", welcome back to Aarogya Hospital. I am Ananya at reception. Ask about doctors, timings, or tell me a department to book an OPD token.",
                "வணக்கம் " + name + ", ஆரோக்கியா மருத்துவமனைக்கு மீண்டும் வருக. மருத்துவர் இருப்பு, நேரங்கள் கேட்கலாம் அல்லது ஓபிடி டோக்கன் பதிவு செய்யலாம்.",
                "Vanakkam " + name + "! Welcome back. Ananya pesuren. Doctors, timings kekalam illa OPD token book pannalam.");
    }

    @Transactional
    public Map<String, Object> processTurn(String callSid, String userText, String dtmfDigit, String languageOverride) {
        long tStart = System.nanoTime();
        IvrCallSession session = sessionRepository.findByCallSid(callSid)
                .orElseThrow(() -> new NotFoundException("IVR session not found: " + callSid));
        if (!"ACTIVE".equals(session.getCallStatus())) {
            throw new IllegalStateException("Call session is already " + session.getCallStatus());
        }

        if (languageOverride != null && List.of("en", "ta", "en-ta").contains(languageOverride)) {
            session.setSelectedLanguage(languageOverride);
        }

        String input = (userText != null && !userText.isBlank()) ? userText.trim() : (dtmfDigit != null ? dtmfDigit.trim() : "");
        addTurn(session, "PATIENT", session.getSelectedLanguage(), session.getCurrentStage(), "USER_INPUT", input);

        List<Map<String, Object>> liveDepts = listLiveDepartments();
        List<Map<String, Object>> liveDoctors = listLiveDoctors();
        Map<String, Object> lookup = patientService.lookupByMobile(session.getCallerMobile(), session.getPatient() != null);
        List<Map<String, Object>> activeTokensToday = session.getPatient() != null
                ? getActiveTokensToday(session.getPatient().getId())
                : List.of();

        Map<String, Object> aiPayload = new LinkedHashMap<>();
        aiPayload.put("call_sid", callSid);
        aiPayload.put("user_text", input);
        aiPayload.put("dtmf_digit", dtmfDigit);
        aiPayload.put("language", session.getSelectedLanguage());
        aiPayload.put("stage", session.getCurrentStage());
        aiPayload.put("caller_mobile_present", session.getCallerMobile() != null && !session.getCallerMobile().isBlank());
        aiPayload.put("verified", true);
        aiPayload.put("include_tts", true);
        aiPayload.put("lookup", lookup);
        aiPayload.put("departments", liveDepts);
        aiPayload.put("doctors", liveDoctors);
        aiPayload.put("booked_token_number", session.getBookedTokenNumber());
        aiPayload.put("active_tokens_today", activeTokensToday);
        aiPayload.put("patient_linked", session.getPatient() != null);
        aiPayload.put("abha_linked", session.getPatient() != null && session.getPatient().isAbhaLinked());
        if (session.getPatient() != null) {
            aiPayload.put("patient_name", session.getPatient().getFullName());
            aiPayload.put("patient_code", session.getPatient().getPatientCode());
        }

        long tAi = System.nanoTime();
        Map<String, Object> aiResult;
        try {
            aiResult = aiClientService.ivrTurn(aiPayload);
        } catch (Exception e) {
            log.warn("AI service unreachable during IVR turn, using local receptionist fallback: {}", e.getMessage());
            aiResult = deterministicFallback(session, input, dtmfDigit, liveDepts);
        }
        long aiMs = (System.nanoTime() - tAi) / 1_000_000L;

        String nextLang = String.valueOf(aiResult.getOrDefault("language", session.getSelectedLanguage()));
        if (List.of("en", "ta", "en-ta").contains(nextLang)) {
            session.setSelectedLanguage(nextLang);
        }
        String action = String.valueOf(aiResult.getOrDefault("action", "NONE"));
        String intent = String.valueOf(aiResult.getOrDefault("intent", "UNKNOWN"));
        String reply = String.valueOf(aiResult.getOrDefault("reply", "How else may I assist you today?"));
        String nextStage = String.valueOf(aiResult.getOrDefault("next_stage", session.getCurrentStage()));
        @SuppressWarnings("unchecked")
        Map<String, Object> slots = aiResult.get("slots") instanceof Map ? (Map<String, Object>) aiResult.get("slots") : Map.of();

        Map<String, Object> actionOutcome = new LinkedHashMap<>();
        Map<String, Object> securityAlert = null;
        OpdToken confirmedToken = null;
        boolean tokenAnnouncedAloud = false;
        boolean replyModifiedByBackend = false;

        switch (action) {
            case "SECURITY_REFUSAL" -> {
                nextStage = "RECEPTION_ASSIST";
                @SuppressWarnings("unchecked")
                Map<String, Object> secEv = aiResult.get("securityEvent") instanceof Map
                        ? (Map<String, Object>) aiResult.get("securityEvent")
                        : Map.of();
                String evType = String.valueOf(secEv.getOrDefault("eventType", "UNAUTHORIZED_DB_INFO"));
                String baseSeverity = String.valueOf(secEv.getOrDefault("severity", "MEDIUM"));
                String detectedIntent = String.valueOf(secEv.getOrDefault("detectedIntent", intent));
                String reason = String.valueOf(secEv.getOrDefault("reason",
                        aiResult.getOrDefault("securityReason", "Unauthorized internal query detected")));
                String actionTaken = String.valueOf(secEv.getOrDefault("actionTaken", "REFUSED"));

                SecurityEvent savedSec = auditService.recordIvrSecurityEvent(
                        evType,
                        baseSeverity,
                        session.getCallerMobile(),
                        callSid,
                        input,
                        detectedIntent,
                        reason,
                        actionTaken,
                        true);

                securityAlert = new LinkedHashMap<>();
                securityAlert.put("eventId", savedSec.getId());
                securityAlert.put("category", savedSec.getEventType());
                securityAlert.put("severity", savedSec.getSeverity());
                securityAlert.put("repeatCount", savedSec.getRepeatCount());
                securityAlert.put("riskScore", savedSec.getRiskScore());
                securityAlert.put("callerFlagged", savedSec.isCallerFlagged());
                securityAlert.put("actionTaken", savedSec.getActionTaken());
                actionOutcome.put("securityBlocked", true);
                actionOutcome.put("securityEventId", savedSec.getId());
                actionOutcome.put("callerFlagged", savedSec.isCallerFlagged());
            }
            case "SET_LANGUAGE" -> {
                replyModifiedByBackend = true;
                nextStage = "RECEPTION_ASSIST";
                reply = localized(nextLang,
                        "Sure, I will speak with you in English. Ask about doctors, timings, or book an OPD token.",
                        "நிச்சயமாக, இனி தமிழில் பேசலாம். மருத்துவர் இருப்பு, நேரங்கள் அல்லது ஓபிடி டோக்கன் பற்றி கேட்கலாம்.",
                        "Sure! Ippo Tanglish-la pesalam. Doctors, timings, illa OPD token book pannalam.");
            }
            case "IDENTIFY_MOBILE" -> {
                replyModifiedByBackend = true;
                String rawMob = slots.get("mobile_number") != null ? String.valueOf(slots.get("mobile_number")) : input;
                String normalized = PatientService.normalizeMobile(rawMob);
                if (normalized == null || normalized.isBlank()) {
                    reply = localized(nextLang,
                            "Please share a valid 10-digit mobile number, or your name, age, and gender to register.",
                            "சரியான 10 இலக்க மொபைல் எண்ணை அல்லது பெயர், வயது, பாலினம் கூறவும்.",
                            "Valid 10-digit mobile number, illa name, age, gender sollunga.");
                } else {
                    session.setCallerMobile(normalized);
                    List<Patient> matched = patientRepository.findByMobileNumber(normalized);
                    if (!matched.isEmpty()) {
                        session.setPatient(matched.get(0));
                        session.setVerified(true);
                        String pendingDept = slots.get("department_code") != null ? String.valueOf(slots.get("department_code")).toUpperCase() : null;
                        if (pendingDept != null && !pendingDept.isBlank()) {
                            confirmedToken = tryBookToken(session, pendingDept, nextLang, callSid, actionOutcome);
                            if (confirmedToken != null) {
                                reply = buildSpokenTokenAnnouncement(confirmedToken, nextLang, matched.get(0).getFullName());
                                nextStage = "TOKEN_CONFIRMED";
                                tokenAnnouncedAloud = true;
                            }
                        } else {
                            nextStage = "RECEPTION_ASSIST";
                            reply = localized(nextLang,
                                    "Thank you! I found your profile under " + matched.get(0).getFullName() + ". Shall I book a token or check doctor timings?",
                                    "நன்றி! " + matched.get(0).getFullName() + " என்ற பதிவு உள்ளது. டோக்கன் பதிவு செய்யட்டுமா?",
                                    "Thanks! " + matched.get(0).getFullName() + " profile kedaichuduchu. Token book pannalama?");
                        }
                    } else {
                        nextStage = "PATIENT_REGISTRATION";
                        reply = localized(nextLang,
                                "This looks like a new number. Please tell me your full name, age, and gender (for example: 'Name Ravi Kumar, age 32, male'). ABHA is optional.",
                                "இது புதிய எண். உங்கள் பெயர், வயது மற்றும் பாலினம் கூறவும் (உதாரணம்: பெயர் ரவி குமார், வயது 32, ஆண்).",
                                "Idhu new number. Full name, age, gender sollunga (ex: 'Name Ravi Kumar, age 32, male'). ABHA optional.");
                    }
                }
            }
            case "REGISTER_PATIENT" -> {
                replyModifiedByBackend = true;
                Map<String, Object> pReq = new LinkedHashMap<>();
                pReq.put("fullName", slots.getOrDefault("full_name", "New Patient"));
                pReq.put("age", slots.getOrDefault("age", 30));
                pReq.put("gender", slots.getOrDefault("gender", "OTHER"));
                pReq.put("mobileNumber", session.getCallerMobile());
                pReq.put("mobileVerified", session.getCallerMobile() != null && !session.getCallerMobile().isBlank());
                pReq.put("preferredLanguage", nextLang);
                pReq.put("abhaLinked", slots.getOrDefault("abha_linked", false));
                if (slots.get("abha_id") != null) pReq.put("abhaId", slots.get("abha_id"));
                Patient registered = patientService.registerPatient(pReq, "ivr-system", "IVR", callSid);
                session.setPatient(registered);
                session.setVerified(true);
                actionOutcome.put("patientCode", registered.getPatientCode());

                String pendingDept = slots.get("department_code") != null ? String.valueOf(slots.get("department_code")).toUpperCase() : null;
                if (pendingDept != null && !pendingDept.isBlank()) {
                    confirmedToken = tryBookToken(session, pendingDept, nextLang, callSid, actionOutcome);
                    if (confirmedToken != null) {
                        reply = localized(nextLang,
                                "Thank you, " + registered.getFullName() + ". Registered with ID " + registered.getPatientCode() + ". " + buildSpokenTokenAnnouncement(confirmedToken, nextLang, registered.getFullName()),
                                "நன்றி, " + registered.getFullName() + ". நோயாளி எண் " + registered.getPatientCode() + ". " + buildSpokenTokenAnnouncement(confirmedToken, nextLang, registered.getFullName()),
                                "Thanks " + registered.getFullName() + "! Patient ID " + registered.getPatientCode() + ". " + buildSpokenTokenAnnouncement(confirmedToken, nextLang, registered.getFullName()));
                        nextStage = "TOKEN_CONFIRMED";
                        tokenAnnouncedAloud = true;
                    } else {
                        nextStage = "RECEPTION_ASSIST";
                        reply = localized(nextLang,
                                "Registration complete! Patient ID " + registered.getPatientCode() + ". " + actionOutcome.getOrDefault("errorMessage", "Which department would you like?"),
                                "பதிவு முடிந்தது! நோயாளி எண் " + registered.getPatientCode() + ". எந்த துறை வேண்டும்?",
                                "Registration complete! Patient ID " + registered.getPatientCode() + ". Endha department venum?");
                    }
                } else {
                    nextStage = "RECEPTION_ASSIST";
                    reply = localized(nextLang,
                            "Thank you, " + registered.getFullName() + ". Patient ID " + registered.getPatientCode() + " is ready. Which department would you like to book?",
                            "நன்றி, " + registered.getFullName() + ". நோயாளி எண் " + registered.getPatientCode() + ". எந்த துறையில் டோக்கன் வேண்டும்?",
                            "Thanks " + registered.getFullName() + "! Patient ID " + registered.getPatientCode() + ". Endha department token venum?");
                }
            }
            case "BOOK_TOKEN" -> {
                replyModifiedByBackend = true;
                String deptCode = String.valueOf(slots.getOrDefault("department_code", "GEN")).toUpperCase();
                if (session.getPatient() == null) {
                    nextStage = "PATIENT_REGISTRATION";
                    String deptName = departmentRepository.findByCodeIgnoreCase(deptCode).map(Department::getName).orElse(deptCode);
                    reply = localized(nextLang,
                            "I can book a " + deptName + " token right away. Since you are a new caller, please share your full name, age, and gender (for example: 'Name Ravi Kumar, age 32, male').",
                            deptName + " பிரிவில் டோக்கன் பதிவு செய்கிறேன். புதிய நோயாளி என்பதால் பெயர், வயது, பாலினம் கூறவும்.",
                            deptName + "-la token book panna ready! Full name, age, gender sollunga (ex: 'Name Ravi Kumar, age 32, male').");
                } else {
                    confirmedToken = tryBookToken(session, deptCode, nextLang, callSid, actionOutcome);
                    if (confirmedToken != null) {
                        nextStage = "TOKEN_CONFIRMED";
                        tokenAnnouncedAloud = true;
                        reply = buildSpokenTokenAnnouncement(confirmedToken, nextLang, session.getPatient().getFullName());
                    } else if (Boolean.TRUE.equals(actionOutcome.get("duplicate"))) {
                        nextStage = "RECEPTION_ASSIST";
                        reply = localized(nextLang,
                                "You already have an active OPD token in that department today. Would you like another department or to check your booking?",
                                "அந்தத் துறையில் இன்று உங்களுக்கு ஏற்கனவே டோக்கன் உள்ளது. வேறு துறை வேண்டுமா?",
                                "Andha department-la ungaluku today already active token iruku. Vera department venuma?");
                    } else {
                        nextStage = "RECEPTION_ASSIST";
                        reply = localized(nextLang,
                                "I could not book that token: " + actionOutcome.getOrDefault("errorMessage", "Department unavailable") + ". Would you like another department?",
                                "இப்போது டோக்கன் பதிவு செய்ய முடியவில்லை: " + actionOutcome.getOrDefault("errorMessage", "பிரிவு கிடைக்கவில்லை"),
                                "Ippo token book panna mudiyala: " + actionOutcome.getOrDefault("errorMessage", "Department unavailable"));
                    }
                }
            }
            case "CANCEL_TOKEN" -> {
                replyModifiedByBackend = true;
                String tokNum = String.valueOf(slots.getOrDefault("token_number", session.getBookedTokenNumber() != null ? session.getBookedTokenNumber() : ""));
                if (tokNum.isBlank()) {
                    reply = localized(nextLang,
                            "Please share the OPD token number to cancel, for example OPD-20261223-GEN-001.",
                            "ரத்து செய்ய வேண்டிய ஓபிடி டோக்கன் எண்ணைக் கூறவும்.",
                            "Cancel panna vendiya OPD token number sollunga.");
                } else {
                    try {
                        Long patientId = session.getPatient() != null ? session.getPatient().getId() : null;
                        OpdToken cancelled = tokenService.cancelByTokenNumber(tokNum, patientId, "Cancelled via Reception Helpline", "ivr-system", "IVR");
                        invalidateDeptCache();
                        actionOutcome.put("cancelledToken", cancelled.getTokenNumber());
                        reply = localized(nextLang,
                                "Your token " + cancelled.getTokenNumber() + " for " + cancelled.getDepartment().getName() + " has been cancelled. Anything else I can help with?",
                                "உங்கள் டோக்கன் " + cancelled.getTokenNumber() + " ரத்து செய்யப்பட்டது. வேறு உதவி வேண்டுமா?",
                                "Unga token " + cancelled.getTokenNumber() + " cancel aayiduchu. Vera help venuma?");
                    } catch (Exception ex) {
                        reply = localized(nextLang,
                                "Could not cancel that token: " + ex.getMessage() + ".",
                                "டோக்கனை ரத்து செய்ய முடியவில்லை: " + ex.getMessage(),
                                "Cancel panna mudiyala: " + ex.getMessage());
                    }
                }
                nextStage = "RECEPTION_ASSIST";
            }
            case "CHECK_QUEUE" -> {
                replyModifiedByBackend = true;
                String deptCode = String.valueOf(slots.getOrDefault("department_code", "GEN")).toUpperCase();
                Optional<Department> opt = departmentRepository.findByCodeIgnoreCase(deptCode);
                if (opt.isPresent()) {
                    Department d = opt.get();
                    long waiting = tokenRepository.countByBookingDateAndDepartmentIdAndStatusIn(
                            LocalDate.now(), d.getId(), ACTIVE_TOKEN_STATUSES);
                    long booked = tokenRepository.countByBookingDateAndDepartmentIdAndStatusNot(LocalDate.now(), d.getId(), "CANCELLED");
                    long rem = Math.max(0, d.getDailyCapacity() - booked);
                    reply = localized(nextLang,
                            d.getName() + " has " + waiting + " patient(s) in queue and " + rem + " slot(s) left today. Shall I book a token?",
                            d.getTamilName() + " வரிசையில் " + waiting + " நோயாளிகள் உள்ளனர்; " + rem + " இடங்கள் மீதமுள்ளன. டோக்கன் பதிவு செய்யட்டுமா?",
                            d.getName() + "-la " + waiting + " patients queue-la irukanga, " + rem + " slots left. Token book pannava?");
                }
                nextStage = "RECEPTION_ASSIST";
            }
            case "DOCTOR_AVAILABILITY", "CONSULTATION_TIMINGS", "DEPARTMENT_INFO", "HOSPITAL_INFO", "POLICY_INFO", "LIST_DEPARTMENTS", "MY_BOOKING" -> {
                nextStage = "RECEPTION_ASSIST";
            }
            case "END_CALL" -> {
                session.setCallStatus("COMPLETED");
                session.setEndedAt(LocalDateTime.now());
                session.setDurationSeconds((int) Duration.between(session.getStartedAt(), session.getEndedAt()).toSeconds());
                nextStage = "COMPLETED";
                aiClientService.clearIvrContext(callSid);
            }
            default -> {
                if (!"COMPLETED".equals(nextStage)) {
                    nextStage = "RECEPTION_ASSIST";
                }
            }
        }

        // Reuse inline TTS synthesized by ai-service when the backend did not modify reply (saves 1 full HTTP hop!)
        @SuppressWarnings("unchecked")
        Map<String, Object> inlineAudio = aiResult.get("audio") instanceof Map ? (Map<String, Object>) aiResult.get("audio") : null;
        Map<String, Object> audio;
        long ttsMs = 0L;
        if (!replyModifiedByBackend && inlineAudio != null && Boolean.TRUE.equals(inlineAudio.get("available"))) {
            audio = inlineAudio;
            Object lm = inlineAudio.get("latencyMs");
            ttsMs = lm instanceof Number ? ((Number) lm).longValue() : 0L;
        } else {
            long tTts = System.nanoTime();
            audio = safeTts(reply, session.getSelectedLanguage());
            ttsMs = (System.nanoTime() - tTts) / 1_000_000L;
        }

        session.setCurrentStage(nextStage);
        session.setDurationSeconds((int) Math.max(1, Duration.between(session.getStartedAt(), LocalDateTime.now()).toSeconds()));
        sessionRepository.save(session);
        addTurn(session, "IVR", session.getSelectedLanguage(), nextStage, intent, reply);
        eventService.broadcast("IVR_CALL_UPDATED", sessionSummaryDto(session));

        Map<String, Object> aiTimings = aiResult.get("timingsMs") instanceof Map
                ? (Map<String, Object>) aiResult.get("timingsMs")
                : Map.of();
        long backendTotalMs = (System.nanoTime() - tStart) / 1_000_000L;
        Map<String, Object> timingsMs = new LinkedHashMap<>();
        timingsMs.put("aiMs", aiMs);
        timingsMs.put("ragMs", aiTimings.getOrDefault("ragMs", 0));
        timingsMs.put("llmMs", aiTimings.getOrDefault("llmMs", 0));
        timingsMs.put("ttsMs", ttsMs);
        timingsMs.put("backendTotalMs", backendTotalMs);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("callSid", callSid);
        resp.put("language", session.getSelectedLanguage());
        resp.put("stage", session.getCurrentStage());
        resp.put("callStatus", session.getCallStatus());
        resp.put("intent", intent);
        resp.put("action", action);
        resp.put("reply", reply);
        resp.put("verified", session.isVerified());
        resp.put("patientLinked", session.getPatient() != null);
        resp.put("patientName", session.getPatient() != null ? session.getPatient().getFullName() : null);
        resp.put("abhaLinked", session.getPatient() != null && session.getPatient().isAbhaLinked());
        resp.put("bookedTokenNumber", session.getBookedTokenNumber());
        resp.put("tokenAnnouncedAloud", tokenAnnouncedAloud);
        resp.put("actionOutcome", actionOutcome);
        if (securityAlert != null) {
            resp.put("securityAlert", securityAlert);
        }
        resp.put("token", confirmedToken != null ? tokenService.toDto(confirmedToken) : null);
        resp.put("audio", audio);
        resp.put("timingsMs", timingsMs);
        return resp;
    }

    private List<Map<String, Object>> getActiveTokensToday(Long patientId) {
        return tokenRepository.findByPatientIdAndBookingDateAndStatusInOrderByBookedAtDesc(
                        patientId, LocalDate.now(), ACTIVE_TOKEN_STATUSES)
                .stream()
                .map(t -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("tokenNumber", t.getTokenNumber());
                    m.put("departmentCode", t.getDepartment().getCode());
                    m.put("departmentName", t.getDepartment().getName());
                    m.put("doctorName", t.getDoctor().getFullName());
                    m.put("queuePosition", t.getQueuePosition());
                    m.put("status", t.getStatus());
                    return m;
                }).toList();
    }

    private OpdToken tryBookToken(IvrCallSession session, String deptCode, String lang, String callSid, Map<String, Object> actionOutcome) {
        try {
            OpdToken tok = tokenService.bookToken(
                    session.getPatient().getId(),
                    deptCode,
                    null,
                    LocalDate.now(),
                    "IVR",
                    "Booked via Hospital Helpline (" + lang + ")",
                    callSid,
                    "ivr-system",
                    "IVR");
            invalidateDeptCache();
            session.setBookedTokenNumber(tok.getTokenNumber());
            actionOutcome.put("token", tokenService.toDto(tok));
            return tok;
        } catch (DuplicateBookingException dup) {
            actionOutcome.put("duplicate", true);
            return null;
        } catch (Exception ex) {
            actionOutcome.put("errorMessage", ex.getMessage());
            return null;
        }
    }

    private String buildSpokenTokenAnnouncement(OpdToken tok, String lang, String patientName) {
        String room = tok.getDoctor().getRoomNumber() != null ? tok.getDoctor().getRoomNumber() : tok.getDepartment().getLocation();
        return localized(lang,
                "Your appointment is confirmed, " + patientName + ". OPD token number: "
                        + tok.getTokenNumber()
                        + ". Department: " + tok.getDepartment().getName()
                        + ". Doctor: " + tok.getDoctor().getFullName()
                        + ", Room " + room
                        + ". Date: " + tok.getBookingDate()
                        + ". Queue position: " + tok.getQueuePosition()
                        + ". Please arrive 15 minutes early. An SMS copy has also been sent. Anything else I can help with?",
                "முன்பதிவு உறுதி செய்யப்பட்டது, " + patientName + ". உங்கள் ஓபிடி டோக்கன் எண்: "
                        + tok.getTokenNumber()
                        + ". துறை: " + tok.getDepartment().getTamilName()
                        + ". மருத்துவர்: " + tok.getDoctor().getFullName()
                        + ", அறை " + room
                        + ". வரிசை எண்: " + tok.getQueuePosition()
                        + ". 15 நிமிடம் முன்பாக வரவும். SMS அனுப்பப்பட்டுள்ளது. வேறு உதவி வேண்டுமா?",
                "Appointment confirm aayiduchu, " + patientName + ". OPD token number: "
                        + tok.getTokenNumber()
                        + ". Department: " + tok.getDepartment().getName()
                        + ". Doctor: " + tok.getDoctor().getFullName()
                        + ", Room " + room
                        + ". Queue #" + tok.getQueuePosition()
                        + ". 15 minutes munnaadi vaanga. SMS anupiruken. Vera help venuma?");
    }

    @Transactional
    public Map<String, Object> endCall(String callSid) {
        IvrCallSession session = sessionRepository.findByCallSid(callSid)
                .orElseThrow(() -> new NotFoundException("IVR session not found: " + callSid));
        if ("ACTIVE".equals(session.getCallStatus())) {
            session.setCallStatus("COMPLETED");
            session.setEndedAt(LocalDateTime.now());
            session.setDurationSeconds((int) Math.max(1, Duration.between(session.getStartedAt(), session.getEndedAt()).toSeconds()));
            session.setCurrentStage("COMPLETED");
            sessionRepository.save(session);
            eventService.broadcast("IVR_CALL_UPDATED", sessionSummaryDto(session));
        }
        aiClientService.clearIvrContext(callSid);
        return sessionSummaryDto(session);
    }

    public List<Map<String, Object>> getSessionSms(String callSid) {
        return smsLogRepository.findByCallSidOrderBySentAtAsc(callSid).stream().map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("messageType", s.getMessageType());
            m.put("status", s.getStatus());
            m.put("tokenNumber", s.getTokenNumber());
            m.put("messageBody", s.getMessageBody());
            m.put("sentAt", s.getSentAt().toString());
            return m;
        }).toList();
    }

    public List<Map<String, Object>> listLiveDepartments() {
        LocalDate today = LocalDate.now();
        long now = System.currentTimeMillis();
        if (!cachedDepts.isEmpty() && today.equals(deptsCachedDate) && (now - deptsCachedAtMs) < DEPT_CACHE_TTL_MS) {
            return cachedDepts;
        }
        // Single grouped count query replaces 10 per-department COUNT queries
        Map<Long, Long> usedMap = new HashMap<>();
        for (Object[] row : tokenRepository.countActiveByDepartmentOnDate(today)) {
            usedMap.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        List<Map<String, Object>> result = departmentRepository.findByActiveTrueOrderByNameAsc().stream().map(d -> {
            long used = usedMap.getOrDefault(d.getId(), 0L);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.getId());
            m.put("code", d.getCode());
            m.put("name", d.getName());
            m.put("tamilName", d.getTamilName());
            m.put("location", d.getLocation());
            m.put("dailyCapacity", d.getDailyCapacity());
            m.put("bookedToday", used);
            m.put("remaining", Math.max(0, d.getDailyCapacity() - used));
            m.put("description", d.getDescription());
            return m;
        }).toList();
        cachedDepts = result;
        deptsCachedDate = today;
        deptsCachedAtMs = now;
        return result;
    }

    public List<Map<String, Object>> listLiveDoctors() {
        long now = System.currentTimeMillis();
        if (!cachedDoctors.isEmpty() && (now - doctorsCachedAtMs) < DOCTOR_CACHE_TTL_MS) {
            return cachedDoctors;
        }
        // Single bulk query for all active sessions replaces 30 per-doctor queries
        Map<Long, List<Map<String, Object>>> sessionsByDoctor = new HashMap<>();
        for (OpdSession s : opdSessionRepository.findByActiveTrue()) {
            if (s.getDoctor() == null) continue;
            sessionsByDoctor.computeIfAbsent(s.getDoctor().getId(), k -> new ArrayList<>())
                    .add(Map.<String, Object>of(
                            "label", s.getSessionLabel(),
                            "days", s.getDayPattern(),
                            "time", s.getStartTime() + "-" + s.getEndTime()
                    ));
        }
        List<Map<String, Object>> result = doctorRepository.findAll().stream().map(doc -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("fullName", doc.getFullName());
            m.put("departmentCode", doc.getDepartment().getCode());
            m.put("departmentName", doc.getDepartment().getName());
            m.put("qualification", doc.getQualification());
            m.put("specialization", doc.getSpecialization());
            m.put("roomNumber", doc.getRoomNumber());
            m.put("consultationFee", doc.getConsultationFee());
            m.put("available", doc.isAvailable());
            m.put("sessions", sessionsByDoctor.getOrDefault(doc.getId(), List.of()));
            return m;
        }).toList();
        cachedDoctors = result;
        doctorsCachedAtMs = now;
        return result;
    }

    public Map<String, Object> getSessionWithTranscript(Long id) {
        IvrCallSession s = sessionRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("IVR session not found: " + id));
        Map<String, Object> dto = new LinkedHashMap<>(sessionSummaryDto(s));
        dto.put("turns", turnRepository.findBySessionIdOrderByTurnIndexAsc(s.getId()).stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("turnIndex", t.getTurnIndex());
            m.put("speaker", t.getSpeaker());
            m.put("language", t.getLanguage());
            m.put("stage", t.getStage());
            m.put("intent", t.getIntent());
            m.put("text", t.getMessageText());
            m.put("createdAt", t.getCreatedAt().toString());
            return m;
        }).toList());
        return dto;
    }

    public Map<String, Object> sessionSummaryDto(IvrCallSession s) {
        boolean unmasked = auditService.isPrivilegedViewer();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.getId());
        m.put("callSid", s.getCallSid());
        m.put("callerMobile", unmasked ? (s.getCallerMobile() != null ? s.getCallerMobile() : "Private") : PatientService.maskMobile(s.getCallerMobile()));
        m.put("patientCode", s.getPatient() != null ? s.getPatient().getPatientCode() : null);
        m.put("selectedLanguage", s.getSelectedLanguage());
        m.put("currentStage", s.getCurrentStage());
        m.put("callStatus", s.getCallStatus());
        m.put("verified", s.isVerified());
        m.put("durationSeconds", s.getDurationSeconds());
        m.put("bookedTokenNumber", s.getBookedTokenNumber());
        m.put("errorDetail", s.getErrorDetail());
        m.put("startedAt", s.getStartedAt().toString());
        m.put("endedAt", s.getEndedAt() != null ? s.getEndedAt().toString() : null);
        return m;
    }

    private void addTurn(IvrCallSession session, String speaker, String lang, String stage, String intent, String text) {
        int nextIdx = turnRepository.countBySessionId(session.getId()) + 1;
        IvrTranscriptTurn turn = new IvrTranscriptTurn();
        turn.setSession(session);
        turn.setTurnIndex(nextIdx);
        turn.setSpeaker(speaker);
        turn.setLanguage(lang);
        turn.setStage(stage);
        turn.setIntent(intent);
        turn.setMessageText(text);
        turn.setCreatedAt(LocalDateTime.now());
        turnRepository.save(turn);
    }

    private Map<String, Object> safeTts(String text, String lang) {
        try {
            return aiClientService.synthesizeSpeech(text, lang);
        } catch (Exception e) {
            return Map.of("available", false, "reason", "TTS service unavailable");
        }
    }

    private String localized(String lang, String en, String ta, String enta) {
        return switch (lang) {
            case "ta" -> ta;
            case "en-ta" -> enta;
            default -> en;
        };
    }

    private Map<String, Object> deterministicFallback(IvrCallSession session, String input, String dtmf, List<Map<String, Object>> depts) {
        String lower = input.toLowerCase();
        String d = dtmf != null ? dtmf : "";
        if ("1".equals(d)) return Map.of("action", "SET_LANGUAGE", "language", "en", "intent", "SELECT_LANGUAGE", "next_stage", "RECEPTION_ASSIST", "slots", Map.of(), "reply", "English selected.");
        if ("2".equals(d)) return Map.of("action", "SET_LANGUAGE", "language", "ta", "intent", "SELECT_LANGUAGE", "next_stage", "RECEPTION_ASSIST", "slots", Map.of(), "reply", "தமிழ் தேர்வு செய்யப்பட்டது.");
        if ("3".equals(d)) return Map.of("action", "SET_LANGUAGE", "language", "en-ta", "intent", "SELECT_LANGUAGE", "next_stage", "RECEPTION_ASSIST", "slots", Map.of(), "reply", "Tanglish selected.");
        for (Map<String, Object> dept : depts) {
            String code = String.valueOf(dept.get("code"));
            String name = String.valueOf(dept.get("name")).toLowerCase();
            if (lower.contains(name) || lower.contains(code.toLowerCase())) {
                return Map.of("action", "BOOK_TOKEN", "language", session.getSelectedLanguage(), "intent", "BOOK_TOKEN", "next_stage", "TOKEN_CONFIRMED", "slots", Map.of("department_code", code), "reply", "Booking token.");
            }
        }
        return Map.of("action", "NONE", "language", session.getSelectedLanguage(), "intent", "RETRY", "next_stage", "RECEPTION_ASSIST", "slots", Map.of(), "reply", "Could you repeat that? Ask about doctors, timings, queues, or book an OPD token.");
    }
}
