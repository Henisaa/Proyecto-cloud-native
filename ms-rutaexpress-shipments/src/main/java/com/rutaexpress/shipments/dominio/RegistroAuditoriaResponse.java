package com.rutaexpress.shipments.dominio;

import java.time.Instant;

public record RegistroAuditoriaResponse(
        String eventId,
        String shipmentId,
        String eventType,
        String routingKey,
        String detail,
        Instant occurredAt,
        Instant receivedAt,
        String source
) {
    public static RegistroAuditoriaResponse desde(RegistroAuditoriaEnvio registro) {
        return new RegistroAuditoriaResponse(
                registro.getEventId(),
                registro.getShipmentId(),
                registro.getTipoEvento(),
                registro.getRoutingKey(),
                registro.getDetalle(),
                registro.getOcurridoEn(),
                registro.getRecibidoEn(),
                "RABBITMQ"
        );
    }
}
