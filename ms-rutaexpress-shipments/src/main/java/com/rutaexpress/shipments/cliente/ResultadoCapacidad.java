package com.rutaexpress.shipments.cliente;

public record ResultadoCapacidad(
        long serviceId,
        String serviceCode,
        boolean available,
        String vehicleTypeSelected,
        int remainingSlots,
        String message
) {
}
