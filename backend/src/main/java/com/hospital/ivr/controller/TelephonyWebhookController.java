package com.hospital.ivr.controller;

import com.hospital.ivr.service.IvrService;
import com.hospital.ivr.service.TelephonyProviderService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Integration-ready inbound telephony webhooks for Twilio and Exotel.
 */
@RestController
@RequestMapping("/api/webhooks/telephony")
public class TelephonyWebhookController {

    private final TelephonyProviderService telephonyService;
    private final IvrService ivrService;

    public TelephonyWebhookController(TelephonyProviderService telephonyService, IvrService ivrService) {
        this.telephonyService = telephonyService;
        this.ivrService = ivrService;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return telephonyService.getStatus();
    }

    @PostMapping(value = "/twilio/inbound", produces = MediaType.APPLICATION_XML_VALUE)
    public String twilioInbound(@RequestParam(value = "CallSid", required = false) String callSid,
                                @RequestParam(value = "From", required = false) String from) {
        var started = ivrService.startCall(from, "en");
        return telephonyService.buildTwilioInboundTwiml(String.valueOf(started.get("callSid")));
    }

    @PostMapping(value = "/twilio/gather", produces = MediaType.APPLICATION_XML_VALUE)
    public String twilioGather(@RequestParam("callSid") String callSid,
                               @RequestParam(value = "Digits", required = false) String digits) {
        var res = ivrService.processTurn(callSid, null, digits, null);
        String reply = String.valueOf(res.getOrDefault("reply", "Thank you for calling.")).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Response>
                    <Say language="en-IN">%s</Say>
                    <Gather input="dtmf speech" action="/api/webhooks/telephony/twilio/gather?callSid=%s" method="POST" timeout="8"/>
                </Response>
                """.formatted(reply, callSid);
    }

    @PostMapping("/exotel/inbound")
    public Map<String, Object> exotelInbound(@RequestParam(value = "CallSid", required = false) String callSid,
                                             @RequestParam(value = "From", required = false) String from) {
        return telephonyService.buildExotelInboundPayload(callSid, from);
    }
}
