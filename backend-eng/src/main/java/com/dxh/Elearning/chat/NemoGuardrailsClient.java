package com.dxh.Elearning.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import java.util.Map;
import java.util.LinkedHashMap;

/** Fail closed: an unavailable policy service must never authorize a vocabulary write. */
@Component
public class NemoGuardrailsClient {
    private final RestTemplate http;
    private final ObjectMapper mapper;
    private final String baseUrl;

    public NemoGuardrailsClient(ObjectMapper mapper,
            @Value("${ielts-sensei.service.url:http://localhost:5000}") String baseUrl) {
        this.mapper = mapper;
        this.baseUrl = baseUrl;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        this.http = new RestTemplate(factory);
    }

    public boolean allowDialog(String message, String term, String context) {
        return check("dialog", payload(message, term, context));
    }

    public boolean allowSave(String message, String term, String context, ChatAssistantResult result) {
        Map<String, Object> payload = payload(message, term, context);
        payload.put("tool", "save_vocabulary");
        payload.put("result", mapper.convertValue(result, Map.class));
        return check("execution", payload);
    }

    private Map<String, Object> payload(String message, String term, String context) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", message);
        if (term != null) {
            payload.put("mode", "reading");
            payload.put("term", term);
            payload.put("context", context);
        }
        return payload;
    }

    private boolean check(String kind, Map<String, Object> payload) {
        Map<?, ?> decision = http.postForObject(baseUrl + "/internal/guardrails/" + kind, payload, Map.class);
        return decision != null && Boolean.TRUE.equals(decision.get("allowed"));
    }
}
