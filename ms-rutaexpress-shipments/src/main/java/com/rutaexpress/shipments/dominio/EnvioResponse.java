package com.rutaexpress.shipments.dominio;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record EnvioResponse(
        String id,
        String trackingCode,
        long serviceId,
        String serviceCode,
        String serviceType,
        String status,
        String zone,
        String vehicleType,
        String recipientName,
        String recipientEmail,
        String recipientPhone,
        String originAddress,
        String destinationAddress,
        BigDecimal weightKg,
        BigDecimal volumeM3,
        int packagesCount,
        BigDecimal price,
        String customerEmail,
        boolean capacityReserved,
        String capacityStatus,
        /** Transiciones que se pueden hacer hoy, ya calculadas con la regla de capacidad. */
        List<String> allowedTransitions,
        /** true cuando la reserva fue rechazada y el envío sigue ACEPTADO: se puede pedir de nuevo. */
        boolean canRetryCapacity,
        Instant createdAt,
        Instant updatedAt
) {
    public static EnvioResponse desde(Envio envio) {
        return new EnvioResponse(
                envio.getId(),
                envio.getTrackingCode(),
                envio.getServiceId(),
                envio.getServiceCode(),
                envio.getServiceType(),
                envio.getStatus().name(),
                envio.getZone(),
                envio.getVehicleType(),
                envio.getRecipientName(),
                envio.getRecipientEmail(),
                envio.getRecipientPhone(),
                envio.getOriginAddress(),
                envio.getDestinationAddress(),
                envio.getWeightKg(),
                envio.getVolumeM3(),
                envio.getPackagesCount(),
                envio.getPrice(),
                envio.getCustomerEmail(),
                envio.isCapacityReserved(),
                envio.getCapacityStatus().name(),
                envio.getStatus().transicionesPermitidas(envio.getCapacityStatus()).stream()
                        .map(Enum::name)
                        .toList(),
                envio.getStatus() == EstadoEnvio.ACEPTADO && envio.getCapacityStatus() == EstadoCapacidad.RECHAZADA,
                envio.getCreatedAt(),
                envio.getUpdatedAt()
        );
    }
}
