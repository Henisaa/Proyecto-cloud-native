package com.rutaexpress.shipments.mensajeria;

/** Payload del comando capacity.reserve / capacity.release. Los valores numéricos viajan como Double, igual que en catalog. */
public record ComandoCapacidadPayload(
        String shipmentId,
        long serviceId,
        String zone,
        String vehicleType,
        int packagesCount,
        double weightKg,
        double volumeM3
) {
}
