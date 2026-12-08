package com.rutaexpress.kafkaadmin;

public record VentanaConteoDto(
    String key,
    String windowType,
    String windowStart,
    String windowEnd,
    long count
) {
}
