package com.hospital.ivr.controller;

import com.hospital.ivr.service.AiClientService;
import com.hospital.ivr.service.TelephonyProviderService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
public class HealthController {

    private final AiClientService aiClientService;
    private final TelephonyProviderService telephonyService;

    public HealthController(AiClientService aiClientService, TelephonyProviderService telephonyService) {
        this.aiClientService = aiClientService;
        this.telephonyService = telephonyService;
    }

    @GetMapping("/api/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "service", "hospital-ivr-backend",
                "timestamp", Instant.now().toString(),
                "telephony", telephonyService.getStatus(),
                "aiService", aiClientService.health()
        );
    }
}
