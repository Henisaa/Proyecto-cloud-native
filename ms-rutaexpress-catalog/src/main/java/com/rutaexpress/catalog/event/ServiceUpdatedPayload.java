package com.rutaexpress.catalog.event;

public record ServiceUpdatedPayload(
    long serviceId,
    String code,
    String status,
    boolean active
) {
}
