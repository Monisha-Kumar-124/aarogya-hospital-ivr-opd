package com.hospital.ivr.service;

import com.hospital.ivr.entity.*;
import com.hospital.ivr.exception.DuplicateBookingException;
import com.hospital.ivr.exception.NotFoundException;
import com.hospital.ivr.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class IvrService {

    private static final Logger log = LoggerFactory.getLogger(IvrService.class);
    private static final SecureRandom RNG = new SecureRandom();

    private final IvrCallSessionRepository sessionRepository;
    private final IvrTranscriptTurnRepository turnRepository;
    private final DepartmentRepository departmentRepository;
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

        IvrCallSession session = new IvrCallSession();
        session.setCallSid(callSid);
        session.setCallerMobile(normalized);
        session.setSelectedLanguage(lang);
        session.setCurrentStage("LANGUAGE_SELECTION");
        session.setCallStatus("ACTIVE");
        session.setVerified(false);
        session.setStartedAt(LocalDateTime.now());
        IvrCallSession saved = sessionRepository.save(session);

        Map<String, Object> lookup = patientService.lookupByMobile(normalized, false);
        String greeting = switch (lang) {
            case "ta" -> "ஆரோக்கியா பல்நோக்கு மருத்துவமனைக்கு நல்வரவு. ஆங்கிலத்திற்கு 1, தமிழுக்கு 2, தங்கிலீஷுக்கு 3 அழுத்தவும். அல்லது நேரடியாகப் பேசுங்கள்.";
            case "en-ta" -> "Vanakkam! Aarogya Multi-Specialty Hospital AI Helpdesk. Press 1 English, 2 Tamil, 3 Tanglish — illa direct-aa pesunga!";
            default -> "Welcome to Aarogya Multi-Specialty Hospital AI Helpdesk. Press 1 for English, 2 for Tamil, or 3 for Tamil-English, or tell me how I can help you today.";
        };
        addTurn(saved, "IVR", lang, "LANGUAGE_SELECTION", "GREETING", greeting);
        eventService.broadcast("IVR_CALL_UPDATED", sessionSummaryDto(saved));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("callSid", callSid);
        resp.put("sessionId", saved.getId());
        resp.put("callerMobile", normalized != null ? normalized : "Missing Caller ID");
        resp.put("selectedLanguage", lang);
        resp.put("stage", saved.getCurrentStage());
        resp.put("lookupMatchType", lookup.get("matchType"));
        resp.put("greeting", greeting);
        resp.put("departments", listLiveDepartments());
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

        // Build grounded context from live DB (never let LLM fabricate departments/tokens/PII)
        Map<String, Object> lookup = patientService.lookupByMobile(session.getCallerMobile(), session.isVerified());
        List<Map<String, Object>> liveDepts = listLiveDepartments();

        Map<String, Object> aiPayload = new LinkedHashMap<>();
        aiPayload.put("call_sid", callSid);
        aiPayload.put("user_text", input);
        aiPayload.put("dtmf_digit", dtmfDigit);
        aiPayload.put("language", session.getSelectedLanguage());
        aiPayload.put("stage", session.getCurrentStage());
        aiPayload.put("caller_mobile_present", session.getCallerMobile() != null && !session.getCallerMobile().isBlank());
        aiPayload.put("verified", session.isVerified());
        aiPayload.put("lookup", lookup);
        aiPayload.put("departments", liveDepts);
        aiPayload.put("booked_token_number", session.getBookedTokenNumber());
        aiPayload.put("patient_linked", session.getPatient() != null);
        if (session.getPatient() != null && session.isVerified()) {
            aiPayload.put("verified_patient_name", session.getPatient().getFullName());
            aiPayload.put("verified_patient_code", session.getPatient().getPatientCode());
        }

        Map<String, Object> aiResult;
        try {
            aiResult = aiClientService.ivrTurn(aiPayload);
        } catch (Exception e) {
            log.warn("AI service unreachable during IVR turn, using deterministic fallback: {}", e.getMessage());
            aiResult = deterministicFallback(session, input, dtmfDigit, liveDepts);
        }

        String nextLang = String.valueOf(aiResult.getOrDefault("language", session.getSelectedLanguage()));
        if (List.of("en", "ta", "en-ta").contains(nextLang)) {
            session.setSelectedLanguage(nextLang);
        }
        String action = String.valueOf(aiResult.getOrDefault("action", "NONE"));
        String intent = String.valueOf(aiResult.getOrDefault("intent", "UNKNOWN"));
        String reply = String.valueOf(aiResult.getOrDefault("reply", "How can I assist you further?"));
        String nextStage = String.valueOf(aiResult.getOrDefault("next_stage", session.getCurrentStage()));
        @SuppressWarnings("unchecked")
        Map<String, Object> slots = aiResult.get("slots") instanceof Map ? (Map<String, Object>) aiResult.get("slots") : Map.of();

        Map<String, Object> actionOutcome = new LinkedHashMap<>();
        OpdToken confirmedToken = null;

        // Execute validated backend actions strictly inside Spring Boot
        switch (action) {
            case "SET_LANGUAGE" -> {
                nextStage = "PATIENT_IDENTIFICATION";
                if (session.getCallerMobile() == null || session.getCallerMobile().isBlank()) {
                    reply = localized(nextLang,
                            "Language set to English. We could not detect your caller ID. Please enter your 10-digit mobile number or tell me your name, age, and gender to register.",
                            "தமிழ் தேர்வு செய்யப்பட்டது. உங்கள் மொபைல் எண் கண்டறியப்படவில்லை. 10 இலக்க மொபைல் எண்ணை உள்ளிடவும் அல்லது புதிய பதிவிற்கு பெயர், வயது, பாலினம் கூறவும்.",
                            "Tanglish set aayiduchu! Caller ID detect aagala. Unga 10-digit mobile number sollunga illa name, age, gender solli register pannunga.");
                } else {
                    String otp = issueOtp(session);
                    actionOutcome.put("otpSent", true);
                    actionOutcome.put("demoOtpHint", "Check SMS Inbox on Virtual Phone");
                    nextStage = "OTP_VERIFICATION";
                    String mType = String.valueOf(lookup.getOrDefault("matchType", "NOT_FOUND"));
                    reply = localized(nextLang,
                            "EXISTING".equals(mType) || "SINGLE".equals(mType) || "SHARED_MOBILE".equals(mType)
                                    ? "Thank you! For your privacy, I have sent a 6-digit verification OTP to your SMS inbox. Please enter or speak the 6-digit OTP."
                                    : "Welcome! I see this mobile number is new. I have sent a 6-digit verification OTP to your SMS inbox. Please enter or speak the 6-digit OTP to verify.",
                            "நன்றி! உங்கள் பாதுகாப்புக்காக 6 இலக்க OTP உங்கள் SMS இன்பாக்ஸிற்கு அனுப்பப்பட்டுள்ளது. அந்த எண்ணை கூறவும் அல்லது விசையில் அழுத்தவும்.",
                            "Thanks! Security-kaga 6-digit OTP unga SMS inbox-ku anupiruken. Andha 6-digit OTP sollunga illa keypad-la type pannunga.");
                    log.debug("Demo OTP issued for callSid={} (stored in sms_logs)", callSid);
                }
            }
            case "SEND_OTP" -> {
                if (slots.get("mobile_number") != null) {
                    session.setCallerMobile(PatientService.normalizeMobile(String.valueOf(slots.get("mobile_number"))));
                }
                if (session.getCallerMobile() != null && !session.getCallerMobile().isBlank()) {
                    issueOtp(session);
                    actionOutcome.put("otpSent", true);
                    nextStage = "OTP_VERIFICATION";
                } else {
                    reply = localized(nextLang,
                            "Please provide a valid 10-digit mobile number so I can send your verification OTP.",
                            "OTP அனுப்ப சரியான 10 இலக்க மொபைல் எண்ணைக் கூறவும்.",
                            "OTP anuppa valid 10-digit mobile number sollunga.");
                }
            }
            case "VERIFY_OTP" -> {
                String code = String.valueOf(slots.getOrDefault("otp", input.replaceAll("[^0-9]", "")));
                session.setOtpAttempts(session.getOtpAttempts() + 1);
                if (session.getOtpCode() != null && session.getOtpCode().equals(code)
                        && (session.getOtpExpiresAt() == null || LocalDateTime.now().isBefore(session.getOtpExpiresAt()))) {
                    session.setVerified(true);
                    actionOutcome.put("verified", true);
                    List<Patient> matched = session.getCallerMobile() != null
                            ? patientRepository.findByMobileNumber(session.getCallerMobile()) : List.of();
                    if (matched.size() == 1) {
                        session.setPatient(matched.get(0));
                        matched.get(0).setMobileVerified(true);
                        patientRepository.save(matched.get(0));
                        nextStage = "DEPARTMENT_SELECTION";
                        reply = localized(nextLang,
                                "OTP verified! Welcome back, " + matched.get(0).getFullName() + ". Which department would you like to book today? Say a department name or press its number (e.g., 1 General Medicine, 2 Cardiology, 3 Orthopedics, 4 Pediatrics).",
                                "OTP சரிபார்க்கப்பட்டது! மீண்டும் வருக, " + matched.get(0).getFullName() + ". இன்று எந்த பிரிவில் டோக்கன் வேண்டும்? (1 பொது மருத்துவம், 2 இதய மருத்துவம், 3 எலும்பு மருத்துவம், 4 குழந்தைகள் மருத்துவம்)",
                                "OTP verify aayiduchu! Welcome back " + matched.get(0).getFullName() + ". Endha department-la token venum? (1 General Medicine, 2 Cardiology, 3 Orthopedics, 4 Pediatrics)");
                    } else if (matched.size() > 1) {
                        session.setPatient(matched.get(0));
                        nextStage = "DEPARTMENT_SELECTION";
                        String names = String.join(", ", matched.stream().map(Patient::getFullName).toList());
                        reply = localized(nextLang,
                                "OTP verified! This is a shared family number linked to: " + names + ". Proceeding with " + matched.get(0).getFullName() + ". Which department would you like to book today?",
                                "OTP சரிபார்க்கப்பட்டது! இந்த எண் குடும்ப உறுப்பினர்களுடன் பகிரப்பட்டுள்ளது: " + names + ". எந்த துறையில் டோக்கன் வேண்டும்?",
                                "OTP verified! Shared family number (" + names + "). Endha department-la token book pannanum?");
                    } else {
                        nextStage = "PATIENT_REGISTRATION";
                        reply = localized(nextLang,
                                "OTP verified! You are a new patient. Please tell me your full name, age, and gender (for example: 'Name Ravi Kumar, age 32, male'). ABHA linkage is completely optional.",
                                "OTP சரிபார்க்கப்பட்டது! நீங்கள் புதிய நோயாளி. உங்கள் பெயர், வயது, பாலினம் கூறவும் (உதாரணம்: பெயர் ரவி குமார், வயது 32, ஆண்).",
                                "OTP verified! Neenga new patient. Unga name, age, gender sollunga (ex: 'Name Ravi Kumar, age 32, male'). ABHA optional dhan.");
                    }
                } else if (session.getOtpAttempts() >= 3) {
                    session.setCallStatus("FAILED");
                    session.setErrorDetail("Max OTP verification attempts exceeded");
                    session.setEndedAt(LocalDateTime.now());
                    nextStage = "COMPLETED";
                    reply = localized(nextLang,
                            "Maximum OTP attempts reached. For security, I am ending this call. Please visit reception or call again.",
                            "அதிகபட்ச OTP முயற்சிகள் முடிந்துவிட்டன. பாதுகாப்புக்காக அழைப்பு துண்டிக்கப்படுகிறது.",
                            "Max OTP attempts reached. Security-kaga call disconnect panren. Reception contact pannunga.");
                } else {
                    actionOutcome.put("verified", false);
                    reply = localized(nextLang,
                            "That OTP did not match. Attempt " + session.getOtpAttempts() + " of 3. Please check your SMS inbox and try again.",
                            "OTP தவறானது. முயற்சி " + session.getOtpAttempts() + "/3. SMS இன்பாக்ஸை சரிபார்த்து மீண்டும் கூறவும்.",
                            "OTP match aagala. Attempt " + session.getOtpAttempts() + "/3. SMS inbox paathu marupadiyum sollunga.");
                }
            }
            case "REGISTER_PATIENT" -> {
                Map<String, Object> pReq = new LinkedHashMap<>();
                pReq.put("fullName", slots.getOrDefault("full_name", "New IVR Patient"));
                pReq.put("age", slots.getOrDefault("age", 30));
                pReq.put("gender", slots.getOrDefault("gender", "OTHER"));
                pReq.put("mobileNumber", session.getCallerMobile());
                pReq.put("mobileVerified", session.isVerified());
                pReq.put("preferredLanguage", nextLang);
                pReq.put("abhaLinked", slots.getOrDefault("abha_linked", false));
                if (slots.get("abha_id") != null) pReq.put("abhaId", slots.get("abha_id"));
                Patient registered = patientService.registerPatient(pReq, "ivr-system", "IVR", callSid);
                session.setPatient(registered);
                nextStage = "DEPARTMENT_SELECTION";
                actionOutcome.put("patientCode", registered.getPatientCode());
                reply = localized(nextLang,
                        "Registration complete! Your Patient ID is " + registered.getPatientCode() + ". ABHA linkage is optional. Which department would you like to book today?",
                        "பதிவு முடிந்தது! உங்கள் நோயாளி எண் " + registered.getPatientCode() + ". எந்த துறையில் டோக்கன் பதிவு செய்ய வேண்டும்?",
                        "Registration complete! Patient ID " + registered.getPatientCode() + ". Endha department-la token venum?");
            }
            case "BOOK_TOKEN" -> {
                if (!session.isVerified() || session.getPatient() == null) {
                    nextStage = session.isVerified() ? "PATIENT_REGISTRATION" : "OTP_VERIFICATION";
                    reply = localized(nextLang,
                            "Before booking a token, please verify your OTP and complete patient identification.",
                            "டோக்கன் பதிவு செய்வதற்கு முன் OTP சரிபார்ப்பை முடிக்கவும்.",
                            "Token book panna munnaadi OTP verify pannunga.");
                } else {
                    String deptCode = String.valueOf(slots.getOrDefault("department_code", "GEN")).toUpperCase();
                    try {
                        confirmedToken = tokenService.bookToken(
                                session.getPatient().getId(),
                                deptCode,
                                null,
                                LocalDate.now(),
                                "IVR",
                                "Booked via AI IVR (" + nextLang + ")",
                                callSid,
                                "ivr-system",
                                "IVR");
                        session.setBookedTokenNumber(confirmedToken.getTokenNumber());
                        nextStage = "CONFIRMATION";
                        actionOutcome.put("token", tokenService.toDto(confirmedToken));
                        reply = localized(nextLang,
                                "Confirmed! Your OPD token is " + confirmedToken.getTokenNumber()
                                        + " for " + confirmedToken.getDepartment().getName()
                                        + " with " + confirmedToken.getDoctor().getFullName()
                                        + " on " + confirmedToken.getBookingDate()
                                        + ". Queue position #" + confirmedToken.getQueuePosition()
                                        + ". A confirmation SMS has been sent to your phone.",
                                "உறுதி செய்யப்பட்டது! உங்கள் ஓபிடி டோக்கன் எண் " + confirmedToken.getTokenNumber()
                                        + ". துறை: " + confirmedToken.getDepartment().getTamilName()
                                        + ". மருத்துவர்: " + confirmedToken.getDoctor().getFullName()
                                        + ". வரிசை எண் #" + confirmedToken.getQueuePosition()
                                        + ". உறுதிப்படுத்தல் SMS அனுப்பப்பட்டுள்ளது.",
                                "Confirmed! Unga OPD token " + confirmedToken.getTokenNumber()
                                        + " | " + confirmedToken.getDepartment().getName()
                                        + " (" + confirmedToken.getDoctor().getFullName() + ")"
                                        + " | Queue #" + confirmedToken.getQueuePosition()
                                        + ". Confirmation SMS anupirukom!");
                    } catch (DuplicateBookingException dup) {
                        reply = localized(nextLang,
                                "You already have an active token in that department for today. Would you like to choose another department or cancel your existing token?",
                                "அந்தத் துறையில் இன்று உங்களுக்கு ஏற்கனவே செயலில் உள்ள டோக்கன் உள்ளது. வேறு துறை வேண்டுமா?",
                                "Andha department-la ungaluku already active token iruku. Vera department try pannalama?");
                    } catch (Exception ex) {
                        reply = localized(nextLang,
                                "Unable to book token right now: " + ex.getMessage() + ". Would you like to choose another department?",
                                "இப்போது டோக்கன் பதிவு செய்ய முடியவில்லை: " + ex.getMessage(),
                                "Ippo token book panna mudiyala: " + ex.getMessage());
                    }
                }
            }
            case "CANCEL_TOKEN" -> {
                if (!session.isVerified() || session.getPatient() == null) {
                    reply = localized(nextLang, "Please verify your OTP before cancelling a token.", "டோக்கனை ரத்து செய்வதற்கு முன் OTP சரிபார்க்கவும்.", "Cancel panna munnaadi OTP verify pannunga.");
                } else {
                    String tokNum = String.valueOf(slots.getOrDefault("token_number", session.getBookedTokenNumber() != null ? session.getBookedTokenNumber() : ""));
                    if (tokNum.isBlank()) {
                        reply = localized(nextLang, "Please provide the exact token number (e.g. OPD-20261222-GEN-001) to cancel.", "ரத்து செய்ய வேண்டிய டோக்கன் எண்ணைக் கூறவும்.", "Cancel panna token number sollunga.");
                    } else {
                        try {
                            OpdToken cancelled = tokenService.cancelByTokenNumber(tokNum, session.getPatient().getId(), "Cancelled via AI IVR", "ivr-system", "IVR");
                            actionOutcome.put("cancelledToken", cancelled.getTokenNumber());
                            reply = localized(nextLang,
                                    "Your token " + cancelled.getTokenNumber() + " has been cancelled and an SMS confirmation was sent.",
                                    "உங்கள் டோக்கன் " + cancelled.getTokenNumber() + " ரத்து செய்யப்பட்டது.",
                                    "Unga token " + cancelled.getTokenNumber() + " cancel aayiduchu.");
                        } catch (Exception ex) {
                            reply = localized(nextLang, "Could not cancel token: " + ex.getMessage(), "டோக்கனை ரத்து செய்ய முடியவில்லை: " + ex.getMessage(), "Cancel panna mudiyala: " + ex.getMessage());
                        }
                    }
                }
            }
            case "CHECK_QUEUE" -> {
                String deptCode = String.valueOf(slots.getOrDefault("department_code", "GEN")).toUpperCase();
                Optional<Department> opt = departmentRepository.findByCodeIgnoreCase(deptCode);
                if (opt.isPresent()) {
                    Department d = opt.get();
                    long waiting = tokenRepository.countByBookingDateAndDepartmentIdAndStatusIn(
                            LocalDate.now(), d.getId(), List.of("BOOKED", "CHECKED_IN"));
                    reply = localized(nextLang,
                            d.getName() + " currently has " + waiting + " patient(s) waiting in today's queue (capacity " + d.getDailyCapacity() + "). Would you like to book a token?",
                            d.getTamilName() + " பிரிவில் தற்போது " + waiting + " நோயாளிகள் வரிசையில் உள்ளனர்.",
                            d.getName() + "-la ippo " + waiting + " patients queue-la irukanga (capacity " + d.getDailyCapacity() + "). Token book pannalama?");
                }
            }
            case "END_CALL" -> {
                session.setCallStatus("COMPLETED");
                session.setEndedAt(LocalDateTime.now());
                session.setDurationSeconds((int) Duration.between(session.getStartedAt(), session.getEndedAt()).toSeconds());
                nextStage = "COMPLETED";
            }
            default -> { /* keep AI reply */ }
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
        resp.put("bookedTokenNumber", session.getBookedTokenNumber());
        resp.put("actionOutcome", actionOutcome);
        resp.put("token", confirmedToken != null ? tokenService.toDto(confirmedToken) : null);
        resp.put("audio", safeTts(reply, session.getSelectedLanguage()));
        return resp;
    }

    @Transactional
    public Map<String, Object> endCall(String callSid) {
        IvrCallSession session = sessionRepository.findByCallSid(callSid)
                .orElseThrow(() -> new NotFoundException("IVR session not found: " + callSid));
        if ("ACTIVE".equals(session.getCallStatus())) {
            session.setCallStatus(session.getBookedTokenNumber() != null ? "COMPLETED" : "ABANDONED");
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
        m.put("callerMobile", unmasked ? (s.getCallerMobile() != null ? s.getCallerMobile() : "Missing") : PatientService.maskMobile(s.getCallerMobile()));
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

    private String issueOtp(IvrCallSession session) {
        String otp = String.format("%06d", RNG.nextInt(1_000_000));
        session.setOtpCode(otp);
        session.setOtpExpiresAt(LocalDateTime.now().plusMinutes(5));
        session.setOtpAttempts(0);
        smsService.sendOtp(session.getCallerMobile(), otp, session.getCallSid());
        return otp;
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
        if ("LANGUAGE_SELECTION".equals(session.getCurrentStage())) {
            if ("2".equals(d) || lower.contains("tamil") || lower.contains("தமிழ்")) {
                return Map.of("action", "SET_LANGUAGE", "language", "ta", "intent", "SELECT_LANGUAGE", "next_stage", "PATIENT_IDENTIFICATION", "slots", Map.of(), "reply", "தமிழ் தேர்வு.");
            }
            if ("3".equals(d) || lower.contains("tanglish") || lower.contains("mix")) {
                return Map.of("action", "SET_LANGUAGE", "language", "en-ta", "intent", "SELECT_LANGUAGE", "next_stage", "PATIENT_IDENTIFICATION", "slots", Map.of(), "reply", "Tanglish set.");
            }
            return Map.of("action", "SET_LANGUAGE", "language", "en", "intent", "SELECT_LANGUAGE", "next_stage", "PATIENT_IDENTIFICATION", "slots", Map.of(), "reply", "English selected.");
        }
        if ("OTP_VERIFICATION".equals(session.getCurrentStage()) && input.replaceAll("[^0-9]", "").length() == 6) {
            return Map.of("action", "VERIFY_OTP", "language", session.getSelectedLanguage(), "intent", "VERIFY_OTP", "next_stage", "DEPARTMENT_SELECTION", "slots", Map.of("otp", input.replaceAll("[^0-9]", "")), "reply", "Checking OTP.");
        }
        for (Map<String, Object> dept : depts) {
            String code = String.valueOf(dept.get("code"));
            String name = String.valueOf(dept.get("name")).toLowerCase();
            if (lower.contains(name) || lower.contains(code.toLowerCase())) {
                return Map.of("action", "BOOK_TOKEN", "language", session.getSelectedLanguage(), "intent", "BOOK_TOKEN", "next_stage", "CONFIRMATION", "slots", Map.of("department_code", code), "reply", "Booking token.");
            }
        }
        return Map.of("action", "NONE", "language", session.getSelectedLanguage(), "intent", "RETRY", "next_stage", session.getCurrentStage(), "slots", Map.of(), "reply", "Please repeat clearly or use the numeric keypad.");
    }
}
