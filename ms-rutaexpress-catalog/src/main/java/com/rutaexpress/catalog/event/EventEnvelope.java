package com.rutaexpress.catalog.event;

import java.time.Instant;
import java.util.UUID;

public record EventEnvelope<T>(
    String eventId,
    String type,
    Instant timestamp,
    String traceId,
    String correlationId,
    String source,
    T payload
) {
    public EventEnvelope(String type, T payload) {
        this(
            UUID.randomUUID().toString(),
            type,
            Instant.now(),
            UUID.randomUUID().toString(),
            null,
            "ms-rutaexpress-catalog",
            payload
        );
    }
}
