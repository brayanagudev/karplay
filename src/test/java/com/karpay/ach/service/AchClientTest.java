package com.karpay.ach.service;

import com.karpay.ach.dto.request.AchValidateRequest;
import com.karpay.ach.dto.response.AchValidateResponse;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Exercises AchClient directly against a MockWebServer standing in for the ACH network, proving
 * the request/response contract and the response timeout (Part 4). The Resilience4j retry/circuit
 * breaker annotations only weave in through the Spring AOP proxy, so their behaviour is instead
 * verified end-to-end in the Spring-context integration test.
 */
class AchClientTest {

    private MockWebServer mockWebServer;
    private AchClient achClient;

    @BeforeEach
    void setUp() throws IOException {
        mockWebServer = new MockWebServer();
        mockWebServer.start();

        WebClient webClient = WebClient.builder().baseUrl(mockWebServer.url("/").toString()).build();
        achClient = new AchClient(webClient, 3000);
    }

    @AfterEach
    void tearDown() throws IOException {
        mockWebServer.shutdown();
    }

    @Test
    void parsesSuccessfulAchResponse() {
        mockWebServer.enqueue(new MockResponse()
                .setBody("{\"reference\":\"ACH123456\",\"status\":\"PROCESSING\"}")
                .addHeader("Content-Type", "application/json"));

        AchValidateResponse response = achClient.validate(
                new AchValidateRequest("12345678", "007", "SAVINGS", "1234567890"));

        assertThat(response.reference()).isEqualTo("ACH123456");
        assertThat(response.status()).isEqualTo("PROCESSING");
    }

    @Test
    void aSlowAchResponseTriggersTheConfiguredTimeout() {
        WebClient webClient = WebClient.builder().baseUrl(mockWebServer.url("/").toString()).build();
        AchClient shortTimeoutClient = new AchClient(webClient, 300);

        mockWebServer.enqueue(new MockResponse()
                .setBody("{\"reference\":\"ACH123456\",\"status\":\"PROCESSING\"}")
                .setBodyDelay(2, TimeUnit.SECONDS));

        assertThatThrownBy(() -> shortTimeoutClient.validate(
                new AchValidateRequest("12345678", "007", "SAVINGS", "1234567890")))
                .isInstanceOf(RuntimeException.class);
    }
}
