package com.dxh.Elearning.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.client.reactive.MockClientHttpRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class EmailServiceTest {
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();

    private EmailService service(HttpStatus status) {
        WebClient client = WebClient.builder().baseUrl("https://email.example.test/v3")
                .exchangeFunction(request -> {
                    path.set(request.url().getPath());
                    MockClientHttpRequest output = new MockClientHttpRequest(request.method(), request.url());
                    return request.writeTo(output, ExchangeStrategies.withDefaults())
                            .then(Mono.fromSupplier(() -> {
                                body.set(output.getBodyAsString().block());
                                return ClientResponse.create(status).body("{}").build();
                            }));
                }).build();
        EmailService service = new EmailService(client);
        ReflectionTestUtils.setField(service, "apiKey", "test-provider-key");
        ReflectionTestUtils.setField(service, "fromEmail", "noreply@example.com");
        ReflectionTestUtils.setField(service, "fromName", "EasyEnglish");
        return service;
    }

    @Test
    void verificationEmailUsesBrevoAndContainsRegistrationOtp() throws IOException {
        service(HttpStatus.CREATED).sendVerificationEmail("learner@example.com", "Learner", "01234567");
        assertEquals("/v3/smtp/email", path.get());
        assertTrue(body.get().contains("01234567"));
        assertTrue(body.get().contains("learner@example.com"));
        assertFalse(body.get().contains("confirm-email?"));
    }

    @Test
    void resetEmailContainsTheResetCode() throws IOException {
        service(HttpStatus.CREATED).sendResetPasswordEmail("learner@example.com", "Learner", "reset-test-code");
        assertTrue(body.get().contains("reset-test-code"));
    }

    @Test
    void rejectedVerificationEmailIsReportedAsFailure() {
        assertThrows(IOException.class, () -> service(HttpStatus.UNAUTHORIZED)
                .sendVerificationEmail("learner@example.com", "Learner", "01234567"));
    }
}
