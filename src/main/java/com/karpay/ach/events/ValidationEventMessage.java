package com.karpay.ach.events;

import java.time.Instant;
import java.util.UUID;

/** Message published to Kafka whenever a validation is created or changes status. */
public record ValidationEventMessage(
        UUID validationId,
        String eventType,
        String status,
        String achReference,
        Instant timestamp
) {
}
