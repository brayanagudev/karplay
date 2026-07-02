package com.karpay.ach.events;

import java.util.UUID;

/**
 * Internal domain event published (via {@link org.springframework.context.ApplicationEventPublisher})
 * from within the same transaction that creates/updates a validation. It is only relayed to Kafka
 * after that transaction commits (see {@link ValidationEventListener}), so no event is ever emitted
 * for a change that was rolled back.
 */
public record ValidationDomainEvent(UUID validationId, String eventType, String status, String achReference) {

    public static ValidationDomainEvent created(UUID validationId, String status, String achReference) {
        return new ValidationDomainEvent(validationId, "ValidationCreated", status, achReference);
    }

    public static ValidationDomainEvent statusChanged(UUID validationId, String status, String achReference) {
        return new ValidationDomainEvent(validationId, "ValidationStatusChanged", status, achReference);
    }
}
