package com.rutaexpress.catalog.messaging;

/** Payload tal como llega en el JSON. Los valores por defecto permiten validar campos ausentes con un mensaje claro. */
public record PayloadComandoCapacidad(
    String shipmentId,
    Long serviceId,
    String zone,
    String vehicleType,
    Integer packagesCount,
    Double weightKg,
    Double volumeM3
) {
    public PayloadComandoCapacidad {
        shipmentId = shipmentId != null ? shipmentId : "";
        serviceId = serviceId != null ? serviceId : 0L;
        zone = zone != null ? zone : "";
        packagesCount = packagesCount != null ? packagesCount : 0;
        weightKg = weightKg != null ? weightKg : 0.0;
        volumeM3 = volumeM3 != null ? volumeM3 : 0.0;
    }
}
