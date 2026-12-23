package com.hospital.ivr.controller;

import com.hospital.ivr.service.AiClientService;
import com.hospital.ivr.service.IvrService;
import com.hospital.ivr.service.TelephonyProviderService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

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

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "telephony", telephonyService.getStatus(),
                "departments", ivrService.listLiveDepartments(),
                "demoProfiles", List.of(
                        Map.of("label", "Existing Patient (English · ABHA Linked)", "mobile", "+91-90000-00001", "language", "en", "note", "Aravind Krishnan"),
                        Map.of("label", "Existing Patient (Tamil)", "mobile", "+91-90000-00181", "language", "ta", "note", "Meenakshi Sundaram"),
                        Map.of("label", "Family Shared Mobile (Tanglish)", "mobile", "+91-90000-00901", "language", "en-ta", "note", "Shared household number"),
                        Map.of("label", "New Caller (First Visit)", "mobile", "+91-90000-00988", "language", "en", "note", "New patient registration"),
                        Map.of("label", "Private Number (No Caller ID)", "mobile", "", "language", "en", "note", "Number not detected")
                )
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
        Map<String, Object> asr = aiClientService.transcribeAudio(file.getBytes(), file.getOriginalFilename(), language);
        String transcript = String.valueOf(asr.getOrDefault("text", "")).trim();
        Map<String, Object> turn = ivrService.processTurn(callSid, transcript, null, "auto".equals(language) ? null : language);
        turn.put("transcript", transcript);
        turn.put("asrMeta", asr);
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
