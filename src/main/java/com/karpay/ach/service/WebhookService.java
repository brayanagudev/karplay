package com.karpay.ach.service;

import com.karpay.ach.domain.Validation;
import com.karpay.ach.domain.WebhookEvent;
import com.karpay.ach.domain.enums.ValidationStatus;
import com.karpay.ach.dto.request.AchWebhookRequest;
import com.karpay.ach.events.ValidationDomainEvent;
import com.karpay.ach.exception.ValidationNotFoundException;
import com.karpay.ach.repository.ValidationRepository;
import com.karpay.ach.repository.WebhookEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Set;

/**
 * Handles ACH's asynchronous callback (Part 5). Idempotent by design: a {@code webhook_events}
 * row with a unique (reference, status) constraint records every delivery that was actually
 * applied, so a redelivered event is a safe no-op instead of reprocessing the status change.
 */
@Service
public class WebhookService {

    private static final Logger log = LoggerFactory.getLogger(WebhookService.class);
    private static final Set<String> SUPPORTED_STATUSES = Set.of("APPROVED", "DECLINED");
    private static final String WEBHOOK_ACTOR = "ACH_WEBHOOK";

    private final ValidationRepository validationRepository;
    private final WebhookEventRepository webhookEventRepository;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;

    public WebhookService(ValidationRepository validationRepository,
                           WebhookEventRepository webhookEventRepository,
                           AuditService auditService,
                           ApplicationEventPublisher eventPublisher) {
        this.validationRepository = validationRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
    }

    /** @return true if the event was newly applied, false if it was a duplicate/redelivery no-op. */
    @Transactional
    public boolean processWebhook(AchWebhookRequest payload, String rawBody) {
        String reference = payload.reference();
        String status = payload.status() == null ? null : payload.status().toUpperCase();

        log.info("Received ACH webhook: reference={}, status={}", reference, payload.status());

        if (status == null || !SUPPORTED_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Unsupported ACH webhook status: " + payload.status());
        }

        if (webhookEventRepository.existsByReferenceAndStatus(reference, status)) {
            log.info("Ignoring duplicate ACH webhook delivery reference={} status={}", reference, status);
            return false;
        }

        try {
            webhookEventRepository.save(WebhookEvent.builder()
                    .reference(reference)
                    .status(status)
                    .payload(rawBody)
                    .build());
        } catch (DataIntegrityViolationException e) {
            log.info("Lost the race with a concurrent identical webhook delivery reference={} status={}", reference, status);
            return false;
        }

        Validation validation = validationRepository.findByAchReference(reference)
                .orElseThrow(() -> {
                    log.warn("No validation found with achReference={}. Check that the reference matches " +
                            "one returned by POST /api/v1/validations (achReference field).", reference);
                    return ValidationNotFoundException.forAchReference(reference);
                });

        validation.setStatus(ValidationStatus.valueOf(status));
        validation.setUpdatedAt(Instant.now());
        validationRepository.save(validation);

        auditService.record("VALIDATION", validation.getId().toString(), "WEBHOOK_" + status, WEBHOOK_ACTOR, payload);
        eventPublisher.publishEvent(ValidationDomainEvent.statusChanged(validation.getId(), status, reference));
        return true;
    }
}
