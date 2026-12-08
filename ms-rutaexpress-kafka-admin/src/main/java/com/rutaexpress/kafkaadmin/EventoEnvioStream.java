package com.rutaexpress.kafkaadmin;

import java.time.Instant;
import java.util.UUID;

public record EventoEnvioStream(
    String eventId,
    String shipmentId,
    String trackingCode,
    String serviceType,
    String status,
    String zone,
    Double weightKg,
    Integer packagesCount,
    Double price,
    String timestamp,
    String priorityCategory
) {
    public EventoEnvioStream {
        if (eventId == null) eventId = UUID.randomUUID().toString();
        if (trackingCode == null) {
            String safeId = shipmentId != null ? shipmentId : "";
            String suffix = safeId.length() > 6 ? safeId.substring(safeId.length() - 6) : safeId;
            trackingCode = "RX-" + suffix.toUpperCase();
        }
        if (serviceType == null) serviceType = "ESTANDAR";
        if (status == null) status = "CREADO";
        if (zone == null) zone = "CENTRO";
        if (weightKg == null) weightKg = 2.5;
        if (packagesCount == null) packagesCount = 1;
        if (price == null) price = 4500.0;
        if (timestamp == null) timestamp = Instant.now().toString();
        if (priorityCategory == null) priorityCategory = "ESTANDAR";
    }
}
