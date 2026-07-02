package com.karpay.ach.events;

import com.karpay.ach.config.KafkaTopicConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class KafkaEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventPublisher.class);

    private final KafkaTemplate<String, ValidationEventMessage> kafkaTemplate;

    public KafkaEventPublisher(KafkaTemplate<String, ValidationEventMessage> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(ValidationDomainEvent event) {
        ValidationEventMessage message = new ValidationEventMessage(
                event.validationId(), event.eventType(), event.status(), event.achReference(), Instant.now());

        kafkaTemplate.send(KafkaTopicConfig.VALIDATION_EVENTS_TOPIC, event.validationId().toString(), message)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish {} for validation {}", event.eventType(), event.validationId(), ex);
                    } else {
                        log.debug("Published {} for validation {}", event.eventType(), event.validationId());
                    }
                });
    }
}
