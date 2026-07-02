package com.karpay.ach.service;

import com.karpay.ach.dto.request.AchValidateRequest;
import com.karpay.ach.dto.response.AchValidateResponse;
import com.karpay.ach.exception.AchServiceException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;

/**
 * Outbound client to the (simulated) external ACH network.
 * Wrapped with a timeout on the reactive call plus Resilience4j retry + circuit breaker so a
 * flaky or slow ACH endpoint cannot cascade into our own request threads.
 */
@Service
public class AchClient {

    private static final Logger log = LoggerFactory.getLogger(AchClient.class);

    private final WebClient achWebClient;
    private final Duration responseTimeout;

    public AchClient(WebClient achWebClient, @Value("${app.ach.response-timeout-ms}") int responseTimeoutMs) {
        this.achWebClient = achWebClient;
        this.responseTimeout = Duration.ofMillis(responseTimeoutMs);
    }

    @CircuitBreaker(name = "achClient", fallbackMethod = "fallback")
    @Retry(name = "achClient")
    public AchValidateResponse validate(AchValidateRequest request) {
        return achWebClient.post()
                .uri("/ach/validate")
                .bodyValue(request)
                .retrieve()
                .bodyToMono(AchValidateResponse.class)
                .timeout(responseTimeout)
                .block();
    }

    @SuppressWarnings("unused")
    private AchValidateResponse fallback(AchValidateRequest request, Throwable throwable) {
        log.error("ACH validate call failed for account {} after retries/circuit-breaker: {}",
                request.accountNumber(), throwable.toString());
        throw new AchServiceException("ACH service unavailable after retries", throwable);
    }
}
