package com.rutaexpress.mqadmin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Cuerpo de PUT /api/mq-admin/retention: políticas de TTL y límite para trabajo y DLQ. */
public record RetentionRequest(
        @Min(1000) @Max(2592000000L)
        Long commandTtlMs,
        @Min(1000) @Max(2592000000L)
        Long dlqTtlMs,
        @Min(1) @Max(1000000)
        Integer maxLength
) {
    public RetentionRequest {
        if (commandTtlMs == null) {
            commandTtlMs = 86400000L;
        }
        if (dlqTtlMs == null) {
            dlqTtlMs = 604800000L;
        }
        if (maxLength == null) {
            maxLength = 10000;
        }
    }
}
