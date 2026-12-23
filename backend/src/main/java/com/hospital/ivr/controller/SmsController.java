package com.hospital.ivr.controller;

import com.hospital.ivr.repository.SmsLogRepository;
import com.hospital.ivr.service.AuditService;
import com.hospital.ivr.service.PatientService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/sms")
public class SmsController {

    private final SmsLogRepository smsLogRepository;
    private final AuditService auditService;

    public SmsController(SmsLogRepository smsLogRepository, AuditService auditService) {
        this.smsLogRepository = smsLogRepository;
        this.auditService = auditService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTIONIST','SECURITY_AUDITOR')")
    public Page<Map<String, Object>> list(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        boolean unmasked = auditService.isPrivilegedViewer();
        return smsLogRepository.searchSms(type, status, PageRequest.of(page, Math.min(size, 100))).map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("recipientMobile", unmasked ? s.getRecipientMobile() : PatientService.maskMobile(s.getRecipientMobile()));
            m.put("messageType", s.getMessageType());
            m.put("status", s.getStatus());
            m.put("provider", s.getProvider());
            m.put("tokenNumber", s.getTokenNumber());
            m.put("callSid", s.getCallSid());
            // Hide raw OTP digits in admin monitoring table
            String body = "OTP".equals(s.getMessageType())
                    ? "Aarogya Hospital OTP: ****** (masked in monitoring log)"
                    : s.getMessageBody();
            m.put("messageBody", body);
            m.put("sentAt", s.getSentAt().toString());
            return m;
        });
    }
}
