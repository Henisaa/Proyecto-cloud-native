package com.rutaexpress.shipments.mensajeria;

import java.math.BigDecimal;

/** Payload del evento shipment.status.<ESTADO>, consumido por la auditoría. */
public record EventoEstadoPayload(
        String shipmentId,
        String trackingCode,
        String status,
        long serviceId,
        String serviceCode,
        String vehicleType,
        String zone,
        int packagesCount,
        BigDecimal weightKg,
        String actor
) {
}
