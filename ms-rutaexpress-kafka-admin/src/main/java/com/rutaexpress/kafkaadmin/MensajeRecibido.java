package com.rutaexpress.kafkaadmin;

import java.time.Instant;

public record MensajeRecibido(
    int partition,
    long offset,
    String key,
    String message,
    Instant timestamp
) {
    public MensajeRecibido {
        if (timestamp == null) timestamp = Instant.now();
    }

    public MensajeRecibido(int partition, long offset, String key, String message) {
        this(partition, offset, key, message, Instant.now());
    }
}
