package com.rutaexpress.shipments.comandos;

public record WarehouseTicket(
        String shipmentId,
        String warehouseEmail,
        String recipientName,
        String recipientAddress,
        String serviceName,
        String packageDescription
) {
}
