package com.hospital.ivr.service;

import com.hospital.ivr.entity.OpdToken;
import com.hospital.ivr.entity.SmsLog;
import com.hospital.ivr.repository.SmsLogRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

@Service
public class SmsService {

    private final SmsLogRepository smsLogRepository;
    private final RealtimeEventService eventService;
    private final String provider;

    public SmsService(SmsLogRepository smsLogRepository,
                      RealtimeEventService eventService,
                      @Value("${app.telephony.provider:mock}") String provider) {
        this.smsLogRepository = smsLogRepository;
        this.eventService = eventService;
        this.provider = provider;
    }

    public SmsLog sendSms(String recipientMobile, String messageType, String body, String tokenNumber, String callSid) {
        SmsLog log = new SmsLog();
        log.setRecipientMobile(recipientMobile != null && !recipientMobile.isBlank() ? recipientMobile : "UNKNOWN");
        log.setMessageType(messageType);
        log.setProvider("mock".equalsIgnoreCase(provider) ? "mock" : provider.toLowerCase());
        log.setStatus(recipientMobile == null || recipientMobile.isBlank() ? "FAILED" : "DELIVERED");
        log.setTokenNumber(tokenNumber);
        log.setCallSid(callSid);
        log.setMessageBody(body);
        log.setSentAt(LocalDateTime.now());
        SmsLog saved = smsLogRepository.save(log);
        eventService.broadcast("SMS_SENT", Map.of(
                "id", saved.getId(),
                "messageType", saved.getMessageType(),
                "status", saved.getStatus(),
                "tokenNumber", tokenNumber != null ? tokenNumber : ""
        ));
        return saved;
    }

    public SmsLog sendOtp(String mobile, String otpCode, String callSid) {
        String body = String.format(
                "Aarogya Hospital OTP: %s (valid for 5 minutes). Demo simulation OTP — never share real OTPs.",
                otpCode);
        return sendSms(mobile, "OTP", body, null, callSid);
    }

    public SmsLog sendTokenConfirmation(OpdToken token, String callSid) {
        String mobile = token.getPatient().getMobileNumber();
        String body = String.format(
                "Confirmed! Token %s | Dept: %s (%s) | Date: %s | Queue #%d. Arrive 15 min early.",
                token.getTokenNumber(),
                token.getDepartment().getName(),
                token.getDepartment().getLocation(),
                token.getBookingDate(),
                token.getQueuePosition());
        return sendSms(mobile, "TOKEN_CONFIRMATION", body, token.getTokenNumber(), callSid);
    }

    public SmsLog sendTokenCancellation(OpdToken token) {
        String mobile = token.getPatient().getMobileNumber();
        String body = String.format(
                "Cancelled: OPD token %s for %s on %s. Reason: %s.",
                token.getTokenNumber(),
                token.getDepartment().getName(),
                token.getBookingDate(),
                token.getCancellationReason() != null ? token.getCancellationReason() : "Requested cancellation");
        return sendSms(mobile, "TOKEN_CANCELLATION", body, token.getTokenNumber(), null);
    }

    public SmsLog sendRegistrationConfirmation(String mobile, String patientCode, String name, String callSid) {
        String body = String.format(
                "Welcome to Aarogya Hospital, %s! Your Patient ID is %s. ABHA linkage remains optional.",
                name, patientCode);
        return sendSms(mobile, "REGISTRATION", body, null, callSid);
    }
}
