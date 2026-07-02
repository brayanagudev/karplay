package com.karpay.ach.events;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Relays domain events to Kafka only after the originating DB transaction has committed. */
@Component
public class ValidationEventListener {

    private final KafkaEventPublisher kafkaEventPublisher;

    public ValidationEventListener(KafkaEventPublisher kafkaEventPublisher) {
        this.kafkaEventPublisher = kafkaEventPublisher;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onValidationEvent(ValidationDomainEvent event) {
        kafkaEventPublisher.publish(event);
    }
}
