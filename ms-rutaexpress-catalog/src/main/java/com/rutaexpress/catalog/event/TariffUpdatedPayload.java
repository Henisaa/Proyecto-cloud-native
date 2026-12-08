package com.rutaexpress.catalog.event;

public record TariffUpdatedPayload(
    long serviceId,
    long tariffId,
    String originZone,
    String destinationZone,
    double baseFare,
    double perKmRate,
    double perKgRate,
    double minFare
) {
}
