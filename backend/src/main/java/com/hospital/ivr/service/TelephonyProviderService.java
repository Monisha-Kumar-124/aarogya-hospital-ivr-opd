package com.hospital.ivr.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Provider-adapter abstraction for real Indian/global telephony providers
 * (Twilio, Exotel, Airtel Business, Tata Tele) alongside the default Mock mode.
 */
@Service
public class TelephonyProviderService {

    private final String activeProvider;
    private final String displayNumber;
    private final String twilioSid;
    private final String exotelCallerId;

    public TelephonyProviderService(
            @Value("${app.telephony.provider:mock}") String activeProvider,
            @Value("${app.telephony.display-number:1800-XXX-XXXX}") String displayNumber,
            @Value("${app.telephony.twilio-account-sid:}") String twilioSid,
            @Value("${app.telephony.exotel-caller-id:}") String exotelCallerId) {
        this.activeProvider = activeProvider;
        this.displayNumber = displayNumber;
        this.twilioSid = twilioSid;
        this.exotelCallerId = exotelCallerId;
    }

    public Map<String, Object> getStatus() {
        return Map.of(
                "activeProvider", activeProvider,
                "displayNumber", displayNumber,
                "isDemoPlaceholder", true,
                "twilioConfigured", twilioSid != null && !twilioSid.isBlank(),
                "exotelConfigured", exotelCallerId != null && !exotelCallerId.isBlank(),
                "message", "mock".equalsIgnoreCase(activeProvider)
                        ? "Running in mock/simulator mode. Use Virtual Phone Simulator for full interactive calls."
                        : "Configured for telephony provider: " + activeProvider
        );
    }

    public String buildTwilioInboundTwiml(String callSid) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Response>
                    <Say language="en-IN">Welcome to Aarogya Multi-Specialty Hospital AI Helpdesk.</Say>
                    <Gather numDigits="1" action="/api/webhooks/telephony/twilio/gather?callSid=%s" method="POST" timeout="8">
                        <Say language="en-IN">Press 1 for English, 2 for Tamil, or 3 for Tamil English.</Say>
                    </Gather>
                    <Say language="en-IN">No input received. Please try calling again.</Say>
                </Response>
                """.formatted(escapeXml(callSid != null ? callSid : "UNKNOWN"));
    }

    public Map<String, Object> buildExotelInboundPayload(String callSid, String fromNumber) {
        return Map.of(
                "provider", "exotel",
                "callSid", callSid != null ? callSid : "EXOTEL-DEMO",
                "from", fromNumber != null ? fromNumber : "UNKNOWN",
                "action", "play_greeting",
                "greeting", "Welcome to Aarogya Hospital. Press 1 for English, 2 for Tamil, 3 for Tanglish.",
                "mode", "adapter_ready"
        );
    }

    private String escapeXml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
