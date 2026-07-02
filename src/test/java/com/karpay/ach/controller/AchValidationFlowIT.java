package com.karpay.ach.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.karpay.ach.domain.enums.AccountType;
import com.karpay.ach.dto.request.CreateValidationRequest;
import com.karpay.ach.dto.request.LoginRequest;
import com.karpay.ach.dto.response.TokenResponse;
import com.karpay.ach.dto.response.ValidationResponse;
import com.karpay.ach.repository.ValidationRepository;
import com.karpay.ach.repository.WebhookEventRepository;
import com.karpay.ach.service.HmacSignatureService;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * End-to-end coverage of the ACH validation flow against real Postgres and Redis containers
 * (Testcontainers) with the external ACH network replaced by a MockWebServer we fully control.
 * Covers: create (201), idempotent replay (200, no duplicate row), GET/404, role-based access
 * control (Part 6), and the ACH webhook including its own idempotency (Part 5).
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AchValidationFlowIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("karpay_ach_test")
            .withUsername("karpay")
            .withPassword("karpay");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static MockWebServer achServer;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) throws IOException {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);

        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));

        achServer = new MockWebServer();
        ObjectMapper mapper = new ObjectMapper();
        achServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                try {
                    JsonNode body = mapper.readTree(request.getBody().readUtf8());
                    String accountNumber = body.get("accountNumber").asText();
                    String reference = "ACHTEST" + accountNumber;
                    return new MockResponse()
                            .setResponseCode(200)
                            .addHeader("Content-Type", "application/json")
                            .setBody("{\"reference\":\"" + reference + "\",\"status\":\"PROCESSING\"}");
                } catch (Exception e) {
                    return new MockResponse().setResponseCode(500);
                }
            }
        });
        achServer.start();
        registry.add("app.ach.base-url", () -> achServer.url("/").toString());
        registry.add("app.ach.webhook-hmac-secret", () -> "test-webhook-secret");
    }

    @AfterAll
    static void stopAchServer() throws IOException {
        achServer.shutdown();
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ValidationRepository validationRepository;

    @Autowired
    private WebhookEventRepository webhookEventRepository;

    @Autowired
    private HmacSignatureService hmacSignatureService;

    @Autowired
    private ObjectMapper objectMapper;

    private String loginAs(String username, String password) {
        ResponseEntity<TokenResponse> response = restTemplate.postForEntity(
                "/api/v1/auth/login", new LoginRequest(username, password), TokenResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().accessToken();
    }

    private HttpHeaders authHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private ResponseEntity<ValidationResponse> createValidation(String token, String accountNumber, String idempotencyKey) {
        HttpHeaders headers = authHeaders(token);
        if (idempotencyKey != null) {
            headers.add("Idempotency-Key", idempotencyKey);
        }
        CreateValidationRequest body = new CreateValidationRequest("900000001", "007", AccountType.SAVINGS, accountNumber);
        return restTemplate.exchange("/api/v1/validations", org.springframework.http.HttpMethod.POST,
                new HttpEntity<>(body, headers), ValidationResponse.class);
    }

    @Test
    void createsAValidationAndSubmitsItToAch() {
        String token = loginAs("fintech1", "Fintech#2026");

        ResponseEntity<ValidationResponse> response = createValidation(token, "1000000001", "flow-key-1");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertNotNull(response.getBody());
        assertThat(response.getBody().status()).isEqualTo("PROCESSING");
        assertThat(response.getBody().achReference()).isEqualTo("ACHTEST1000000001");
    }

    @Test
    void repeatingTheSameIdempotencyKeyDoesNotCreateADuplicate() {
        String token = loginAs("fintech1", "Fintech#2026");

        ResponseEntity<ValidationResponse> first = createValidation(token, "1000000002", "flow-key-2");
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID firstId = first.getBody().validationId();

        ResponseEntity<ValidationResponse> second = createValidation(token, "1000000002", "flow-key-2");
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getBody().validationId()).isEqualTo(firstId);

        long count = validationRepository.findAll().stream()
                .filter(v -> "flow-key-2".equals(v.getIdempotencyKey()))
                .count();
        assertThat(count).isEqualTo(1);
    }

    @Test
    void gettingAnUnknownValidationReturns404() {
        String token = loginAs("auditor1", "Auditor#2026");
        HttpHeaders headers = authHeaders(token);

        ResponseEntity<String> response = restTemplate.exchange("/api/v1/validations/" + UUID.randomUUID(),
                org.springframework.http.HttpMethod.GET, new HttpEntity<>(headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void creatingWithoutAuthenticationIsRejected() {
        CreateValidationRequest body = new CreateValidationRequest("900000001", "007", AccountType.SAVINGS, "1000000099");

        ResponseEntity<String> response = restTemplate.postForEntity("/api/v1/validations", body, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void anAuditorCannotCreateAValidation() {
        String token = loginAs("auditor1", "Auditor#2026");
        HttpHeaders headers = authHeaders(token);
        CreateValidationRequest body = new CreateValidationRequest("900000001", "007", AccountType.SAVINGS, "1000000098");

        ResponseEntity<String> response = restTemplate.exchange("/api/v1/validations",
                org.springframework.http.HttpMethod.POST, new HttpEntity<>(body, headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void achWebhookUpdatesStatusAndIsIdempotentForRedeliveries() throws Exception {
        String token = loginAs("fintech1", "Fintech#2026");
        ResponseEntity<ValidationResponse> created = createValidation(token, "1000000003", "flow-key-webhook");
        UUID validationId = created.getBody().validationId();
        String achReference = created.getBody().achReference();

        String webhookBody = objectMapper.writeValueAsString(
                new com.karpay.ach.dto.request.AchWebhookRequest(achReference, "APPROVED"));
        String signature = hmacSignatureService.sign(webhookBody);

        HttpHeaders webhookHeaders = new HttpHeaders();
        webhookHeaders.add("X-ACH-Signature", signature);
        webhookHeaders.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);

        ResponseEntity<Void> first = restTemplate.exchange("/api/v1/webhooks/ach",
                org.springframework.http.HttpMethod.POST, new HttpEntity<>(webhookBody, webhookHeaders), Void.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);

        HttpHeaders authed = authHeaders(token);
        ResponseEntity<ValidationResponse> afterWebhook = restTemplate.exchange(
                "/api/v1/validations/" + validationId, org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(authed), ValidationResponse.class);
        assertThat(afterWebhook.getBody().status()).isEqualTo("APPROVED");

        ResponseEntity<Void> redelivered = restTemplate.exchange("/api/v1/webhooks/ach",
                org.springframework.http.HttpMethod.POST, new HttpEntity<>(webhookBody, webhookHeaders), Void.class);
        assertThat(redelivered.getStatusCode()).isEqualTo(HttpStatus.OK);

        long webhookEventCount = webhookEventRepository.findAll().stream()
                .filter(e -> achReference.equals(e.getReference()) && "APPROVED".equals(e.getStatus()))
                .count();
        assertThat(webhookEventCount).isEqualTo(1);
    }

    @Test
    void achWebhookRejectsAnInvalidSignature() throws Exception {
        String webhookBody = objectMapper.writeValueAsString(
                new com.karpay.ach.dto.request.AchWebhookRequest("ACHTESTUNKNOWN", "APPROVED"));

        HttpHeaders webhookHeaders = new HttpHeaders();
        webhookHeaders.add("X-ACH-Signature", "not-a-valid-signature");
        webhookHeaders.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);

        ResponseEntity<String> response = restTemplate.exchange("/api/v1/webhooks/ach",
                org.springframework.http.HttpMethod.POST, new HttpEntity<>(webhookBody, webhookHeaders), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
