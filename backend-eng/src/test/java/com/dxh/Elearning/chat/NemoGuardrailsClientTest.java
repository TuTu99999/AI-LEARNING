package com.dxh.Elearning.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import org.springframework.http.MediaType;

class NemoGuardrailsClientTest {
    @Test void dialogMustReceiveAnExplicitAllowDecision() {
        var client = new NemoGuardrailsClient(new ObjectMapper(), "http://ai.test");
        var server = MockRestServiceServer.bindTo((RestTemplate) ReflectionTestUtils.getField(client, "http")).build();
        server.expect(requestTo("http://ai.test/internal/guardrails/dialog"))
                .andExpect(jsonPath("$.message").value("resilient"))
                .andRespond(withSuccess("{\"allowed\":true}", MediaType.APPLICATION_JSON));
        assertTrue(client.allowDialog("resilient", null, null));
        server.verify();
    }

    @Test void missingDecisionCannotAuthorizeAWrite() {
        var client = new NemoGuardrailsClient(new ObjectMapper(), "http://ai.test");
        var server = MockRestServiceServer.bindTo((RestTemplate) ReflectionTestUtils.getField(client, "http")).build();
        server.expect(requestTo("http://ai.test/internal/guardrails/execution"))
                .andExpect(jsonPath("$.tool").value("save_vocabulary"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        assertFalse(client.allowSave("resilient", null, null, new ChatAssistantResult()));
        server.verify();
    }

    @Test void unavailablePolicyServiceDoesNotFallBackToAllow() {
        var client = new NemoGuardrailsClient(new ObjectMapper(), "http://ai.test");
        var server = MockRestServiceServer.bindTo((RestTemplate) ReflectionTestUtils.getField(client, "http")).build();
        server.expect(anything()).andRespond(withServerError());
        assertThrows(org.springframework.web.client.RestClientException.class, () -> client.allowDialog("hello", null, null));
        server.verify();
    }
}
