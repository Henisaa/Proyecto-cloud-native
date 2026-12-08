package com.rutaexpress.audit.consumidor;

import jakarta.validation.constraints.NotBlank;

public record EventoAuditoriaPayloadDto(
        @NotBlank(message = "eventId es obligatorio")
        String eventId,
        @NotBlank(message = "shipmentId es obligatorio")
        String shipmentId,
        @NotBlank(message = "timestamp es obligatorio")
        String timestamp,
        String type,
        String source,
        String actor,
        String correlationId,
        String entityType
) {
    public EventoAuditoriaPayloadDto {
        if (type == null) {
            type = "shipment.status.changed";
        }
        if (source == null) {
            source = "ms-rutaexpress-shipments";
        }
        if (actor == null) {
            actor = "SISTEMA";
        }
        if (entityType == null) {
            entityType = "ENVIO";
        }
    }

    public EventoAuditoriaPayloadDto(String eventId, String shipmentId, String timestamp) {
        this(eventId, shipmentId, timestamp, null, null, null, null, null);
    }

    public EventoAuditoriaPayloadDto(
            String eventId,
            String shipmentId,
            String timestamp,
            String type,
            String source,
            String actor,
            String correlationId
    ) {
        this(eventId, shipmentId, timestamp, type, source, actor, correlationId, "ENVIO");
    }
}
