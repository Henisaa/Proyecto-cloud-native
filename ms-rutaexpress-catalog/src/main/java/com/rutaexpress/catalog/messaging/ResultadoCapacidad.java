package com.rutaexpress.catalog.messaging;

public record ResultadoCapacidad(
    String commandId,
    String shipmentId,
    long serviceId,
    EstadoCapacidad estado,
    String vehicleType,
    int capacidadRestante,
    String detalle
) {
}
