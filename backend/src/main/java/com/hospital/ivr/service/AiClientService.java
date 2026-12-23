package com.hospital.ivr.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.client.JdkClientHttpRequestFactory;

@Service
public class AiClientService {

    private final RestClient restClient;
    private final String internalKey;

    public AiClientService(
            @Value("${app.ai-service-url:http://ai-service:8000}") String aiServiceUrl,
            @Value("${app.internal-service-key}") String internalKey) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(120));
        this.restClient = RestClient.builder()
                .baseUrl(aiServiceUrl)
                .requestFactory(requestFactory)
                .build();
        this.internalKey = internalKey;
    }

    public Map<String, Object> chatAssistant(Map<String, Object> payload, String username, String role) {
        return restClient.post()
                .uri("/ai/assistant/chat")
                .header("X-Internal-Service-Key", internalKey)
                .header("X-Verified-Username", username)
                .header("X-Verified-Role", role)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public Map<String, Object> ivrTurn(Map<String, Object> payload) {
        return restClient.post()
                .uri("/ai/ivr/turn")
                .header("X-Internal-Service-Key", internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public void clearIvrContext(String callSid) {
        if (callSid == null || callSid.isBlank()) return;
        try {
            restClient.delete()
                    .uri("/ai/ivr/context/{callSid}", callSid)
                    .header("X-Internal-Service-Key", internalKey)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ignored) {
            // Never block call termination if AI context eviction fails
        }
    }

    public Map<String, Object> ragDocuments(String role) {
        return restClient.get()
                .uri("/ai/rag/documents")
                .header("X-Internal-Service-Key", internalKey)
                .header("X-Verified-Role", role)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public Map<String, Object> ragIngest(boolean includeSecurityTests) {
        return restClient.post()
                .uri("/ai/rag/ingest")
                .header("X-Internal-Service-Key", internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("include_security_test_docs", includeSecurityTests))
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public Map<String, Object> runSecuritySelfTest(String actor, String role) {
        return restClient.post()
                .uri("/ai/security/self-test")
                .header("X-Internal-Service-Key", internalKey)
                .header("X-Verified-Username", actor)
                .header("X-Verified-Role", role)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public Map<String, Object> transcribeAudio(byte[] audioBytes, String filename, String language) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        ByteArrayResource resource = new ByteArrayResource(audioBytes) {
            @Override
            public String getFilename() {
                return filename != null ? filename : "audio.webm";
            }
        };
        body.add("file", resource);
        body.add("language", language != null ? language : "auto");
        return restClient.post()
                .uri("/ai/speech/asr")
                .header("X-Internal-Service-Key", internalKey)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public Map<String, Object> synthesizeSpeech(String text, String language) {
        return restClient.post()
                .uri("/ai/speech/tts")
                .header("X-Internal-Service-Key", internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("text", text, "language", language != null ? language : "en"))
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    public Map<String, Object> health() {
        try {
            return restClient.get()
                    .uri("/health")
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
        } catch (Exception e) {
            return Map.of("status", "unreachable", "error", e.getMessage());
        }
    }
}
