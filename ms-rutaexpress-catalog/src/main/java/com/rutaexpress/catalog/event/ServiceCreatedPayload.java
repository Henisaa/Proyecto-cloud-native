package com.rutaexpress.catalog.event;

public record ServiceCreatedPayload(
    long serviceId,
    String code,
    String name,
    String category,
    double basePrice,
    int estimatedHours
) {
}
