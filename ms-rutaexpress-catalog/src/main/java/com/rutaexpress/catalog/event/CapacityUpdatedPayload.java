package com.rutaexpress.catalog.event;

public record CapacityUpdatedPayload(
    long serviceId,
    long capacityId,
    String zone,
    String vehicleType,
    int maxDailyPackages,
    int currentBookedPackages,
    int availablePackages
) {
}
