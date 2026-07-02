package com.karpay.ach.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.karpay.ach.dto.request.AchWebhookRequest;
import com.karpay.ach.dto.response.WebhookAckResponse;
import com.karpay.ach.exception.InvalidWebhookSignatureException;
import com.karpay.ach.service.HmacSignatureService;
import com.karpay.ach.service.WebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.stream.Collectors;

/**
 * Receives ACH's asynchronous status callback (Part 5). Not JWT-protected: ACH is a third party
 * that would never hold one of our tokens. Authenticity is instead verified with an HMAC signature
 * over the raw request body (see {@link HmacSignatureService}), which is why the body is read as
 * a raw string here rather than bound directly via {@code @RequestBody}.
 */
@Tag(name = "ACH Webhook", description = "Callback used by ACH to report the final validation status")
@RestController
@RequestMapping("/api/v1/webhooks")
public class AchWebhookController {

    private static final Logger log = LoggerFactory.getLogger(AchWebhookController.class);

    private final WebhookService webhookService;
    private final HmacSignatureService signatureService;
    private final ObjectMapper objectMapper;

    public AchWebhookController(WebhookService webhookService, HmacSignatureService signatureService,
                                 ObjectMapper objectMapper) {
        this.webhookService = webhookService;
        this.signatureService = signatureService;
        this.objectMapper = objectMapper;
    }

    @Operation(summary = "ACH status callback", description = "Requires a valid X-ACH-Signature header (HMAC-SHA256 of the raw body)")
    @PostMapping("/ach")
    public ResponseEntity<WebhookAckResponse> handleAchWebhook(HttpServletRequest request,
                                                                @RequestHeader(value = "X-ACH-Signature", required = false) String signature)
            throws IOException {
        String rawBody = request.getReader().lines().collect(Collectors.joining());

        if (!signatureService.isValid(rawBody, signature)) {
            log.warn("Rejected ACH webhook with invalid signature. body={}, X-ACH-Signature={}", rawBody, signature);
            throw new InvalidWebhookSignatureException("Invalid or missing ACH webhook signature");
        }

        AchWebhookRequest payload = objectMapper.readValue(rawBody, AchWebhookRequest.class);
        boolean applied = webhookService.processWebhook(payload, rawBody);

        WebhookAckResponse ack = applied
                ? WebhookAckResponse.applied(payload.reference(), payload.status())
                : WebhookAckResponse.duplicate(payload.reference(), payload.status());

        return ResponseEntity.ok(ack);
    }
}
