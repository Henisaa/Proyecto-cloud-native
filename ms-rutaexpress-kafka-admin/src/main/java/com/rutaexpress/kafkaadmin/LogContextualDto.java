package com.rutaexpress.kafkaadmin;

import java.time.Instant;

public record LogContextualDto(
    String level,
    String correlationId,
    String message,
    Instant timestamp
) {
    public LogContextualDto {
        if (timestamp == null) timestamp = Instant.now();
    }

    public LogContextualDto(String level, String correlationId, String message) {
        this(level, correlationId, message, Instant.now());
    }
}
