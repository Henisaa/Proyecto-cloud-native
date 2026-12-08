package com.rutaexpress.shipments.comandos;

public record ShippingLabel(
        String shipmentId,
        String warehouseEmail,
        String recipientName,
        String recipientAddress,
        String trackingCode
) {
}
