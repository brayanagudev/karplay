package com.karpay.ach.events;

import com.karpay.ach.config.KafkaTopicConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Example downstream consumer (e.g. a notifications service) reacting to validation events.
 * Demonstrates the event-driven flow end-to-end; Karpay's own API does not depend on this consumer.
 */
@Component
public class ValidationEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(ValidationEventConsumer.class);

    @KafkaListener(topics = KafkaTopicConfig.VALIDATION_EVENTS_TOPIC, groupId = "ach-notifications-demo")
    public void onMessage(ValidationEventMessage message) {
        log.info("[notifications-demo] received {} for validation {} -> status={}",
                message.eventType(), message.validationId(), message.status());
    }
}
