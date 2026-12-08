package com.rutaexpress.kafkaadmin;

import java.time.Instant;

public record DeadLetterMensajeDto(
    String dltId,
    String originalTopic,
    String targetDltTopic,
    String key,
    String payload,
    String correlationId,
    String exceptionClass,
    String exceptionMessage,
    String stacktrace,
    Instant failedAt,
    Boolean reprocessed
) {
    public DeadLetterMensajeDto {
        if (failedAt == null) failedAt = Instant.now();
        if (reprocessed == null) reprocessed = false;
    }

    public DeadLetterMensajeDto withReprocessed(boolean value) {
        return new DeadLetterMensajeDto(
            dltId,
            originalTopic,
            targetDltTopic,
            key,
            payload,
            correlationId,
            exceptionClass,
            exceptionMessage,
            stacktrace,
            failedAt,
            value
        );
    }
}
