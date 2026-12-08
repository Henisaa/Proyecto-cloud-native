package com.rutaexpress.catalog.messaging;

/** Comando ya interpretado y validado. commandId es el eventId del sobre: clave de idempotencia. */
public record ComandoCapacidad(
    String commandId,
    TipoComando tipo,
    String shipmentId,
    long serviceId,
    String zona,
    String vehicleType,
    int packagesCount,
    double weightKg,
    double volumeM3
) {
}
