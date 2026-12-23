package com.hospital.ivr.controller;

import com.hospital.ivr.service.AiClientService;
import com.hospital.ivr.service.IvrService;
import com.hospital.ivr.service.TelephonyProviderService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Public endpoints dedicated to the Virtual Phone / IVR Simulator.
 * Shares the exact same Spring Boot services, MySQL DB, and AI pipeline as admin & telephony.
 */
@RestController
@RequestMapping("/api/simulator")
public class SimulatorController {

    private final IvrService ivrService;
    private final AiClientService aiClientService;
    private final TelephonyProviderService telephonyService;

    public SimulatorController(IvrService ivrService,
                               AiClientService aiClientService,
                               TelephonyProviderService telephonyService) {
        this.ivrService = ivrService;
        this.aiClientService = aiClientService;
        this.telephonyService = telephonyService;
    }

    private static Map<String, Object> profile(
            String id,
            String category,
            String categoryLabel,
            String mobile,
            String scenario,
            String language,
            boolean abhaExpected,
            String hint) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("category", category);
        m.put("categoryLabel", categoryLabel);
        m.put("mobile", mobile);
        m.put("label", scenario);
        m.put("scenario", scenario);
        m.put("language", language);
        m.put("abhaExpected", abhaExpected);
        m.put("hint", hint);
        return m;
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        // Privacy-safe synthetic test numbers mapped to distinct seed=42 DB profiles (no names, ages, or ABHA IDs exposed)
        List<Map<String, Object>> profiles = List.of(
                // Category A: Patients with ABHA linked (5 unique synthetic records)
                profile("abha-1", "ABHA_LINKED", "Patients with ABHA Linked", "+91-90000-00001", "ABHA-Linked · Returning Patient", "en", true, "English · Existing profile"),
                profile("abha-2", "ABHA_LINKED", "Patients with ABHA Linked", "+91-90000-00002", "ABHA-Linked · Returning Patient", "en-ta", true, "Tanglish · Existing profile"),
                profile("abha-3", "ABHA_LINKED", "Patients with ABHA Linked", "+91-90000-00003", "ABHA-Linked · Returning Patient", "ta", true, "Tamil · Existing profile"),
                profile("abha-4", "ABHA_LINKED", "Patients with ABHA Linked", "+91-90000-00006", "ABHA-Linked · Senior Citizen", "en", true, "English · Existing profile"),
                profile("abha-5", "ABHA_LINKED", "Patients with ABHA Linked", "+91-90000-00007", "ABHA-Linked · General OPD", "en", true, "English · Existing profile"),

                // Category B: Patients without ABHA linked (5 unique synthetic records)
                profile("noabha-1", "NO_ABHA", "Patients without ABHA Linked", "+91-90000-00181", "No ABHA · Returning Patient", "ta", false, "Tamil · Standard flow"),
                profile("noabha-2", "NO_ABHA", "Patients without ABHA Linked", "+91-90000-00182", "No ABHA · Returning Patient", "en-ta", false, "Tanglish · Standard flow"),
                profile("noabha-3", "NO_ABHA", "Patients without ABHA Linked", "+91-90000-00183", "No ABHA · Returning Patient", "en", false, "English · Standard flow"),
                profile("noabha-4", "NO_ABHA", "Patients without ABHA Linked", "+91-90000-00187", "No ABHA · General OPD", "en", false, "English · Standard flow"),
                profile("noabha-5", "NO_ABHA", "Patients without ABHA Linked", "+91-90000-00188", "No ABHA · Returning Patient", "ta", false, "Tamil · Standard flow"),

                // Category C: Additional demonstration scenarios (4 unique synthetic numbers)
                profile("scen-new", "DEMO_SCENARIOS", "Additional Scenarios", "+91-90000-00988", "First-Time Patient · New Registration", "en", false, "New caller · Registers without ABHA"),
                profile("scen-ret-noabha", "DEMO_SCENARIOS", "Additional Scenarios", "+91-90000-00189", "Returning Patient (No ABHA) · Quick Booking", "en", false, "English · Existing non-ABHA profile"),
                profile("scen-booked", "DEMO_SCENARIOS", "Additional Scenarios", "+91-90000-00365", "Patient with Existing Booking Today", "en", true, "Ask 'Check my booking'"),
                profile("scen-enquiry", "DEMO_SCENARIOS", "Additional Scenarios", "+91-90000-00991", "Hospital Enquiries Only · No Booking", "en", false, "Timings, doctors & queues")
        );

        return Map.of(
                "telephony", telephonyService.getStatus(),
                "departments", ivrService.listLiveDepartments(),
                "demoProfiles", profiles
        );
    }

    @PostMapping("/call/start")
    public Map<String, Object> startCall(@RequestBody(required = false) Map<String, Object> req) {
        String mobile = req != null && req.get("callerMobile") != null ? String.valueOf(req.get("callerMobile")) : "";
        String lang = req != null && req.get("language") != null ? String.valueOf(req.get("language")) : "en";
        return ivrService.startCall(mobile, lang);
    }

    @PostMapping("/call/turn")
    public Map<String, Object> turn(@RequestBody Map<String, Object> req) {
        String callSid = String.valueOf(req.get("callSid"));
        String text = req.get("userText") != null ? String.valueOf(req.get("userText")) : null;
        String dtmf = req.get("dtmfDigit") != null ? String.valueOf(req.get("dtmfDigit")) : null;
        String lang = req.get("language") != null ? String.valueOf(req.get("language")) : null;
        return ivrService.processTurn(callSid, text, dtmf, lang);
    }

    @PostMapping("/call/voice")
    public Map<String, Object> voiceTurn(
            @RequestParam("callSid") String callSid,
            @RequestParam(value = "language", defaultValue = "auto") String language,
            @RequestParam("file") MultipartFile file) throws Exception {
        long tStart = System.nanoTime();
        long tAsr = System.nanoTime();
        Map<String, Object> asr = aiClientService.transcribeAudio(file.getBytes(), file.getOriginalFilename(), language);
        long asrMs = (System.nanoTime() - tAsr) / 1_000_000L;
        String transcript = String.valueOf(asr.getOrDefault("text", "")).trim();
        Map<String, Object> turn = ivrService.processTurn(callSid, transcript, null, "auto".equals(language) ? null : language);
        long endToEndMs = (System.nanoTime() - tStart) / 1_000_000L;

        Map<String, Object> mergedTimings = new LinkedHashMap<>();
        if (turn.get("timingsMs") instanceof Map<?, ?> tm) {
            tm.forEach((k, v) -> mergedTimings.put(String.valueOf(k), v));
        }
        mergedTimings.put("asrMs", asrMs);
        mergedTimings.put("endToEndMs", endToEndMs);

        turn.put("transcript", transcript);
        turn.put("asrMeta", asr);
        turn.put("timingsMs", mergedTimings);
        return turn;
    }

    @PostMapping("/call/end")
    public Map<String, Object> endCall(@RequestBody Map<String, Object> req) {
        return ivrService.endCall(String.valueOf(req.get("callSid")));
    }

    @GetMapping("/call/{callSid}/sms")
    public List<Map<String, Object>> sessionSms(@PathVariable String callSid) {
        return ivrService.getSessionSms(callSid);
    }
}
