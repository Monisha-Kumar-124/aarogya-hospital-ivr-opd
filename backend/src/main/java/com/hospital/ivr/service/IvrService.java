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

    @Transactional
    public Map<String, Object> startCall(String callerMobile, String initialLanguage) {
        String normalized = PatientService.normalizeMobile(callerMobile);
        String callSid = "SIM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String lang = (initialLanguage != null && List.of("en", "ta", "en-ta").contains(initialLanguage)) ? initialLanguage : "en";

        // Identify caller directly without OTP verification
        List<Patient> matched = (normalized != null && !normalized.isBlank())
                ? patientRepository.findByMobileNumber(normalized)
                : List.of();
        Patient linkedPatient = matched.isEmpty() ? null : matched.get(0);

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

        String greeting;
        if (linkedPatient != null) {
            greeting = localized(lang,
                    "Hello " + linkedPatient.getFullName() + ", thank you for calling Aarogya Multi-Specialty Hospital. I am Ananya at reception. You can ask me about doctor availability, consultation timings, departments, hospital hours, or I can book an OPD token for you right away. How may I help you today?",
                    "வணக்கம் " + linkedPatient.getFullName() + ", ஆரோக்கியா பல்நோக்கு மருத்துவமனை வரவேற்பறையில் இருந்து அனன்யா பேசுகிறேன். மருத்துவர் இருப்பு, ஆலோசனை நேரங்கள், துறை விவரங்கள், மருத்துவமனை நேரங்கள் பற்றி கேட்கலாம் அல்லது உடனே ஓபிடி டோக்கன் பதிவு செய்யலாம். இன்று நான் உங்களுக்கு எப்படி உதவலாம்?",
                    "Vanakkam " + linkedPatient.getFullName() + "! Aarogya Multi-Specialty Hospital reception-la irundhu Ananya pesuren. Doctor availability, consultation timings, departments, hospital hours pathi kekalam — illa udane OPD token book pannalam. Enna help venum?");
        } else {
            greeting = localized(lang,
                    "Hello, thank you for calling Aarogya Multi-Specialty Hospital. I am Ananya at reception. You can ask me about our departments, doctor availability, consultation timings, or hospital hours — or ask to book an OPD token directly. How may I assist you today?",
                    "வணக்கம், ஆரோக்கியா பல்நோக்கு மருத்துவமனை வரவேற்பறையில் இருந்து அனன்யா பேசுகிறேன். துறைகள், மருத்துவர் இருப்பு, ஆலோசனை நேரங்கள், மருத்துவமனை நேரங்கள் பற்றி கேட்கலாம் அல்லது ஓபிடி டோக்கன் பதிவு செய்யலாம். இன்று நான் உங்களுக்கு எப்படி உதவலாம்?",
                    "Vanakkam! Aarogya Multi-Specialty Hospital reception-la irundhu Ananya pesuren. Departments, doctor availability, timings, hospital hours pathi kekalam — illa direct-aa OPD token book pannalam. Enna help venum?");
        }

        addTurn(saved, "IVR", lang, "RECEPTION_ASSIST", "GREETING", greeting);
        eventService.broadcast("IVR_CALL_UPDATED", sessionSummaryDto(saved));

        Map<String, Object> lookup = patientService.lookupByMobile(normalized, linkedPatient != null);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("callSid", callSid);
        resp.put("sessionId", saved.getId());
        resp.put("callerMobile", normalized != null ? normalized : "Private Number");
        resp.put("selectedLanguage", lang);
        resp.put("stage", saved.getCurrentStage());
        resp.put("lookupMatchType", lookup.get("matchType"));
        resp.put("patientLinked", linkedPatient != null);
        resp.put("patientName", linkedPatient != null ? linkedPatient.getFullName() : null);
        resp.put("greeting", greeting);
        resp.put("departments", listLiveDepartments());
        resp.put("doctors", listLiveDoctors());
        resp.put("audio", safeTts(greeting, lang));
        return resp;
    }

    @Transactional
    public Map<String, Object> processTurn(String callSid, String userText, String dtmfDigit, String languageOverride) {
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

        Map<String, Object> aiPayload = new LinkedHashMap<>();
        aiPayload.put("call_sid", callSid);
        aiPayload.put("user_text", input);
        aiPayload.put("dtmf_digit", dtmfDigit);
        aiPayload.put("language", session.getSelectedLanguage());
        aiPayload.put("stage", session.getCurrentStage());
        aiPayload.put("caller_mobile_present", session.getCallerMobile() != null && !session.getCallerMobile().isBlank());
        aiPayload.put("verified", true);
        aiPayload.put("lookup", lookup);
        aiPayload.put("departments", liveDepts);
        aiPayload.put("doctors", liveDoctors);
        aiPayload.put("booked_token_number", session.getBookedTokenNumber());
        aiPayload.put("patient_linked", session.getPatient() != null);
        if (session.getPatient() != null) {
            aiPayload.put("patient_name", session.getPatient().getFullName());
            aiPayload.put("patient_code", session.getPatient().getPatientCode());
        }

        Map<String, Object> aiResult;
        try {
            aiResult = aiClientService.ivrTurn(aiPayload);
        } catch (Exception e) {
            log.warn("AI service unreachable during IVR turn, using local receptionist fallback: {}", e.getMessage());
            aiResult = deterministicFallback(session, input, dtmfDigit, liveDepts);
        }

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
        OpdToken confirmedToken = null;
        boolean tokenAnnouncedAloud = false;

        switch (action) {
            case "SET_LANGUAGE" -> {
                nextStage = "RECEPTION_ASSIST";
                reply = localized(nextLang,
                        "Sure, I will speak with you in English. You can ask about doctor availability, consultation timings, departments, or book an OPD token directly.",
                        "நிச்சயமாக, இனி தமிழில் பேசலாம். மருத்துவர் இருப்பு, ஆலோசனை நேரங்கள், துறை விவரங்கள் பற்றி கேட்கலாம் அல்லது ஓபிடி டோக்கன் பதிவு செய்யலாம்.",
                        "Sure! Ippo Tanglish-la pesalam. Doctor availability, timings, departments pathi kekalam illa direct-aa OPD token book pannalam.");
            }
            case "IDENTIFY_MOBILE" -> {
                String rawMob = slots.get("mobile_number") != null ? String.valueOf(slots.get("mobile_number")) : input;
                String normalized = PatientService.normalizeMobile(rawMob);
                if (normalized == null || normalized.isBlank()) {
                    reply = localized(nextLang,
                            "Please share a valid 10-digit mobile number, or tell me your full name, age, and gender to register.",
                            "சரியான 10 இலக்க மொபைல் எண்ணைக் கூறவும், அல்லது புதிய பதிவிற்கு பெயர், வயது, பாலினம் கூறவும்.",
                            "Valid 10-digit mobile number sollunga, illa name, age, gender solli register pannunga.");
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
                                    "Thank you! I found your profile under " + matched.get(0).getFullName() + ". Would you like to book an OPD token or ask about doctor timings?",
                                    "நன்றி! " + matched.get(0).getFullName() + " என்ற பெயரில் உங்கள் பதிவு உள்ளது. எந்த பிரிவில் டோக்கன் வேண்டும் அல்லது மருத்துவர் நேரம் அறிய வேண்டுமா?",
                                    "Thanks! " + matched.get(0).getFullName() + " profile kedaichuduchu. Token book pannalama illa doctor timings kekanuma?");
                        }
                    } else {
                        nextStage = "PATIENT_REGISTRATION";
                        reply = localized(nextLang,
                                "Thank you! I see this is a new number. Please tell me your full name, age, and gender (for example: 'Name Ravi Kumar, age 32, male'). ABHA linkage is completely optional.",
                                "நன்றி! இது புதிய எண். தயவுசெய்து உங்கள் முழுப் பெயர், வயது மற்றும் பாலினம் கூறவும் (உதாரணம்: பெயர் ரவி குமார், வயது 32, ஆண்).",
                                "Thanks! Idhu new number. Unga full name, age, gender sollunga (ex: 'Name Ravi Kumar, age 32, male'). ABHA optional dhan.");
                    }
                }
            }
            case "REGISTER_PATIENT" -> {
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
                                "Thank you, " + registered.getFullName() + ". You are now registered with Patient ID " + registered.getPatientCode() + ". " + buildSpokenTokenAnnouncement(confirmedToken, nextLang, registered.getFullName()),
                                "நன்றி, " + registered.getFullName() + ". உங்கள் நோயாளி எண் " + registered.getPatientCode() + ". " + buildSpokenTokenAnnouncement(confirmedToken, nextLang, registered.getFullName()),
                                "Thanks " + registered.getFullName() + "! Patient ID " + registered.getPatientCode() + ". " + buildSpokenTokenAnnouncement(confirmedToken, nextLang, registered.getFullName()));
                        nextStage = "TOKEN_CONFIRMED";
                        tokenAnnouncedAloud = true;
                    } else {
                        nextStage = "RECEPTION_ASSIST";
                        reply = localized(nextLang,
                                "Registration complete! Your Patient ID is " + registered.getPatientCode() + ". " + actionOutcome.getOrDefault("errorMessage", "Which department would you like to book?"),
                                "பதிவு முடிந்தது! உங்கள் நோயாளி எண் " + registered.getPatientCode() + ". எந்த துறையில் டோக்கன் பதிவு செய்ய வேண்டும்?",
                                "Registration complete! Patient ID " + registered.getPatientCode() + ". Endha department-la token venum?");
                    }
                } else {
                    nextStage = "RECEPTION_ASSIST";
                    reply = localized(nextLang,
                            "Thank you, " + registered.getFullName() + ". Your registration is complete with Patient ID " + registered.getPatientCode() + ". Which department would you like to book an OPD token for, or do you have any questions?",
                            "நன்றி, " + registered.getFullName() + ". உங்கள் பதிவு முடிந்தது, நோயாளி எண் " + registered.getPatientCode() + ". எந்த துறையில் ஓபிடி டோக்கன் வேண்டும்?",
                            "Thanks " + registered.getFullName() + "! Registration complete, Patient ID " + registered.getPatientCode() + ". Endha department-la OPD token book pannanum?");
                }
            }
            case "BOOK_TOKEN" -> {
                String deptCode = String.valueOf(slots.getOrDefault("department_code", "GEN")).toUpperCase();
                if (session.getPatient() == null) {
                    // Direct registration prompt — NO OTP step
                    nextStage = "PATIENT_REGISTRATION";
                    String deptName = departmentRepository.findByCodeIgnoreCase(deptCode).map(Department::getName).orElse(deptCode);
                    reply = localized(nextLang,
                            "I would be happy to book a " + deptName + " OPD token for you. Since you are a new caller, please share your full name, age, and gender (for example: 'Name Ravi Kumar, age 32, male').",
                            deptName + " பிரிவில் ஓபிடி டோக்கன் பதிவு செய்கிறேன். புதிய நோயாளி என்பதால் உங்கள் பெயர், வயது, பாலினம் கூறவும் (உதாரணம்: பெயர் ரவி குமார், வயது 32, ஆண்).",
                            deptName + "-la token book panna ready! New caller-na unga full name, age, gender sollunga (ex: 'Name Ravi Kumar, age 32, male').");
                } else {
                    confirmedToken = tryBookToken(session, deptCode, nextLang, callSid, actionOutcome);
                    if (confirmedToken != null) {
                        nextStage = "TOKEN_CONFIRMED";
                        tokenAnnouncedAloud = true;
                        reply = buildSpokenTokenAnnouncement(confirmedToken, nextLang, session.getPatient().getFullName());
                    } else if (Boolean.TRUE.equals(actionOutcome.get("duplicate"))) {
                        nextStage = "RECEPTION_ASSIST";
                        reply = localized(nextLang,
                                "You already have an active OPD token in that department for today. Would you like to choose another department, check the queue, or cancel your existing token?",
                                "அந்தத் துறையில் இன்று உங்களுக்கு ஏற்கனவே செயலில் உள்ள டோக்கன் உள்ளது. வேறு துறை வேண்டுமா அல்லது பழைய டோக்கனை ரத்து செய்ய வேண்டுமா?",
                                "Andha department-la ungaluku today already active token iruku. Vera department book pannalama illa cancel pannalama?");
                    } else {
                        nextStage = "RECEPTION_ASSIST";
                        reply = localized(nextLang,
                                "I could not book that token right now: " + actionOutcome.getOrDefault("errorMessage", "Department unavailable") + ". Would you like to check another department?",
                                "இப்போது டோக்கன் பதிவு செய்ய முடியவில்லை: " + actionOutcome.getOrDefault("errorMessage", "பிரிவு கிடைக்கவில்லை"),
                                "Ippo token book panna mudiyala: " + actionOutcome.getOrDefault("errorMessage", "Department unavailable"));
                    }
                }
            }
            case "CANCEL_TOKEN" -> {
                String tokNum = String.valueOf(slots.getOrDefault("token_number", session.getBookedTokenNumber() != null ? session.getBookedTokenNumber() : ""));
                if (tokNum.isBlank()) {
                    reply = localized(nextLang,
                            "Please share the OPD token number you would like to cancel, for example OPD-20261223-GEN-001.",
                            "ரத்து செய்ய வேண்டிய ஓபிடி டோக்கன் எண்ணைக் கூறவும்.",
                            "Cancel panna vendiya OPD token number sollunga.");
                } else {
                    try {
                        Long patientId = session.getPatient() != null ? session.getPatient().getId() : null;
                        OpdToken cancelled = tokenService.cancelByTokenNumber(tokNum, patientId, "Cancelled via Reception Helpline", "ivr-system", "IVR");
                        actionOutcome.put("cancelledToken", cancelled.getTokenNumber());
                        reply = localized(nextLang,
                                "Your token " + cancelled.getTokenNumber() + " for " + cancelled.getDepartment().getName() + " has been cancelled. I have also sent a cancellation SMS for your records. Is there anything else I can help you with?",
                                "உங்கள் டோக்கன் " + cancelled.getTokenNumber() + " ரத்து செய்யப்பட்டது. வேறு ஏதேனும் உதவி வேண்டுமா?",
                                "Unga token " + cancelled.getTokenNumber() + " cancel aayiduchu. Vera edhavadhu help venuma?");
                    } catch (Exception ex) {
                        reply = localized(nextLang,
                                "I could not cancel that token: " + ex.getMessage() + ". Please double-check the token number.",
                                "டோக்கனை ரத்து செய்ய முடியவில்லை: " + ex.getMessage(),
                                "Cancel panna mudiyala: " + ex.getMessage());
                    }
                }
                nextStage = "RECEPTION_ASSIST";
            }
            case "CHECK_QUEUE" -> {
                String deptCode = String.valueOf(slots.getOrDefault("department_code", "GEN")).toUpperCase();
                Optional<Department> opt = departmentRepository.findByCodeIgnoreCase(deptCode);
                if (opt.isPresent()) {
                    Department d = opt.get();
                    long waiting = tokenRepository.countByBookingDateAndDepartmentIdAndStatusIn(
                            LocalDate.now(), d.getId(), List.of("BOOKED", "CHECKED_IN", "IN_CONSULTATION"));
                    long booked = tokenRepository.countByBookingDateAndDepartmentIdAndStatusNot(LocalDate.now(), d.getId(), "CANCELLED");
                    long rem = Math.max(0, d.getDailyCapacity() - booked);
                    reply = localized(nextLang,
                            d.getName() + " (" + d.getLocation() + ") currently has " + waiting + " patient(s) in the active queue, with " + rem + " token slot(s) remaining today. Would you like me to book a token for you?",
                            d.getTamilName() + " பிரிவில் தற்போது " + waiting + " நோயாளிகள் வரிசையில் உள்ளனர். இன்று " + rem + " டோக்கன் இடங்கள் மீதமுள்ளன. டோக்கன் பதிவு செய்யட்டுமா?",
                            d.getName() + "-la ippo " + waiting + " patients queue-la irukanga, today " + rem + " slots remaining. Token book pannava?");
                }
                nextStage = "RECEPTION_ASSIST";
            }
            case "DOCTOR_AVAILABILITY", "CONSULTATION_TIMINGS", "DEPARTMENT_INFO", "HOSPITAL_INFO", "POLICY_INFO", "LIST_DEPARTMENTS" -> {
                // Keep rich reply generated by dialogue_engine and stay in RECEPTION_ASSIST for natural follow-up
                nextStage = "RECEPTION_ASSIST";
            }
            case "END_CALL" -> {
                session.setCallStatus("COMPLETED");
                session.setEndedAt(LocalDateTime.now());
                session.setDurationSeconds((int) Duration.between(session.getStartedAt(), session.getEndedAt()).toSeconds());
                nextStage = "COMPLETED";
            }
            default -> {
                if (!"COMPLETED".equals(nextStage)) {
                    nextStage = "RECEPTION_ASSIST";
                }
            }
        }

        session.setCurrentStage(nextStage);
        session.setDurationSeconds((int) Math.max(1, Duration.between(session.getStartedAt(), LocalDateTime.now()).toSeconds()));
        sessionRepository.save(session);
        addTurn(session, "IVR", session.getSelectedLanguage(), nextStage, intent, reply);
        eventService.broadcast("IVR_CALL_UPDATED", sessionSummaryDto(session));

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
        resp.put("bookedTokenNumber", session.getBookedTokenNumber());
        resp.put("tokenAnnouncedAloud", tokenAnnouncedAloud);
        resp.put("actionOutcome", actionOutcome);
        resp.put("token", confirmedToken != null ? tokenService.toDto(confirmedToken) : null);
        resp.put("audio", safeTts(reply, session.getSelectedLanguage()));
        return resp;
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
                "Your appointment is confirmed, " + patientName + ". Please note your OPD token number carefully: "
                        + tok.getTokenNumber()
                        + ". Department: " + tok.getDepartment().getName()
                        + ". Consulting doctor: " + tok.getDoctor().getFullName()
                        + ", Room " + room
                        + ". Appointment date: " + tok.getBookingDate()
                        + ". Your queue position is number " + tok.getQueuePosition()
                        + ". Please arrive 15 minutes early. I have also sent these details by SMS for your convenience. Is there anything else I can assist you with?",
                "உங்கள் முன்பதிவு உறுதி செய்யப்பட்டது, " + patientName + ". உங்கள் ஓபிடி டோக்கன் எண்ணை கவனமாகக் குறித்துக் கொள்ளுங்கள்: "
                        + tok.getTokenNumber()
                        + ". துறை: " + tok.getDepartment().getTamilName()
                        + ". மருத்துவர்: " + tok.getDoctor().getFullName()
                        + ", அறை " + room
                        + ". தேதி: " + tok.getBookingDate()
                        + ". வரிசை எண்: " + tok.getQueuePosition()
                        + ". தயவுசெய்து 15 நிமிடங்களுக்கு முன்பாக வரவும். உங்கள் வசதிக்காக SMS வழியாகவும் இந்த விவரங்களை அனுப்பியுள்ளேன். வேறு ஏதேனும் உதவி வேண்டுமா?",
                "Unga appointment confirm aayiduchu, " + patientName + ". Unga OPD token number-a gavanama note pannikkonga: "
                        + tok.getTokenNumber()
                        + ". Department: " + tok.getDepartment().getName()
                        + ". Doctor: " + tok.getDoctor().getFullName()
                        + ", Room " + room
                        + ". Date: " + tok.getBookingDate()
                        + ". Queue position number " + tok.getQueuePosition()
                        + ". Please 15 minutes munnaadi vaanga. Extra convenience-kaga SMS-um anupiruken. Vera edhavadhu help venuma?");
    }

    @Transactional
    public Map<String, Object> endCall(String callSid) {
        IvrCallSession session = sessionRepository.findByCallSid(callSid)
                .orElseThrow(() -> new NotFoundException("IVR session not found: " + callSid));
        if ("ACTIVE".equals(session.getCallStatus())) {
            session.setCallStatus(session.getBookedTokenNumber() != null ? "COMPLETED" : "COMPLETED");
            session.setEndedAt(LocalDateTime.now());
            session.setDurationSeconds((int) Math.max(1, Duration.between(session.getStartedAt(), session.getEndedAt()).toSeconds()));
            session.setCurrentStage("COMPLETED");
            sessionRepository.save(session);
            eventService.broadcast("IVR_CALL_UPDATED", sessionSummaryDto(session));
        }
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
        return departmentRepository.findByActiveTrueOrderByNameAsc().stream().map(d -> {
            long used = tokenRepository.countByBookingDateAndDepartmentIdAndStatusNot(today, d.getId(), "CANCELLED");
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
    }

    public List<Map<String, Object>> listLiveDoctors() {
        return doctorRepository.findAll().stream().map(doc -> {
            List<Map<String, Object>> sessions = opdSessionRepository.findByDoctorIdAndActiveTrue(doc.getId()).stream()
                    .map(s -> Map.<String, Object>of(
                            "label", s.getSessionLabel(),
                            "days", s.getDayPattern(),
                            "time", s.getStartTime() + "-" + s.getEndTime()
                    )).toList();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("fullName", doc.getFullName());
            m.put("departmentCode", doc.getDepartment().getCode());
            m.put("departmentName", doc.getDepartment().getName());
            m.put("qualification", doc.getQualification());
            m.put("specialization", doc.getSpecialization());
            m.put("roomNumber", doc.getRoomNumber());
            m.put("consultationFee", doc.getConsultationFee());
            m.put("available", doc.isAvailable());
            m.put("sessions", sessions);
            return m;
        }).toList();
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
        return Map.of("action", "NONE", "language", session.getSelectedLanguage(), "intent", "RETRY", "next_stage", "RECEPTION_ASSIST", "slots", Map.of(), "reply", "Could you please repeat that? You can ask about doctor availability, consultation timings, departments, or book an OPD token.");
    }
}
