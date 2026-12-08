package com.rutaexpress.kafkaadmin;

import java.time.Instant;

public record ProcessedMessageRegistro(
    String messageId,
    String orderId,
    String topic,
    Instant processedAt
) {
    public ProcessedMessageRegistro {
        if (processedAt == null) processedAt = Instant.now();
    }

    public ProcessedMessageRegistro(String messageId, String orderId, String topic) {
        this(messageId, orderId, topic, Instant.now());
    }
}
