package com.karpay.ach.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.karpay.ach.dto.request.AchWebhookRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Stands in for the real ACH network: after accepting a validation request it "processes" it in
 * the background and calls back our own webhook with a final APPROVED/DECLINED status, mimicking
 * the real asynchronous behaviour described in Part 5 of the spec without needing an external system.
 */
@Service
public class AchSimulatorService {

    private static final Logger log = LoggerFactory.getLogger(AchSimulatorService.class);

    private final WebClient achWebClient;
    private final HmacSignatureService signatureService;
    private final ObjectMapper objectMapper;
    private final int minDelaySeconds;
    private final int maxDelaySeconds;

    public AchSimulatorService(WebClient achWebClient,
                                HmacSignatureService signatureService,
                                ObjectMapper objectMapper,
                                @Value("${app.ach.simulator.min-delay-seconds}") int minDelaySeconds,
                                @Value("${app.ach.simulator.max-delay-seconds}") int maxDelaySeconds) {
        this.achWebClient = achWebClient;
        this.signatureService = signatureService;
        this.objectMapper = objectMapper;
        this.minDelaySeconds = minDelaySeconds;
        this.maxDelaySeconds = maxDelaySeconds;
    }

    @Async("achSimulatorExecutor")
    public void scheduleAsyncCallback(String reference) {
        try {
            int delay = maxDelaySeconds > minDelaySeconds
                    ? ThreadLocalRandom.current().nextInt(minDelaySeconds, maxDelaySeconds + 1)
                    : minDelaySeconds;
            Thread.sleep(Duration.ofSeconds(delay).toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }

        String status = ThreadLocalRandom.current().nextInt(100) < 80 ? "APPROVED" : "DECLINED";
        try {
            AchWebhookRequest payload = new AchWebhookRequest(reference, status);
            String body = objectMapper.writeValueAsString(payload);
            String signature = signatureService.sign(body);

            achWebClient.post()
                    .uri("/api/v1/webhooks/ach")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-ACH-Signature", signature)
                    .bodyValue(body)
                    .retrieve()
                    .toBodilessEntity()
                    .block();

            log.info("ACH simulator delivered webhook for reference={} status={}", reference, status);
        } catch (Exception e) {
            log.error("ACH simulator failed to deliver webhook for reference={}", reference, e);
        }
    }
}
