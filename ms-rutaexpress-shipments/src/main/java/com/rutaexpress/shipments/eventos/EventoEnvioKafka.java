package com.rutaexpress.shipments.eventos;

/**
 * Evento publicado en `shipments.events` y `audit.timeline`, con identidad y trazabilidad.
 * El servicio de reportes espera: eventId, shipmentId, serviceType, status, timestamp.
 */
public record EventoEnvioKafka(
        String eventId,
        String shipmentId,
        String serviceType,
        String status,
        String timestamp,
        String trackingCode,
        String zone,
        double weightKg,
        int packagesCount,
        double price,
        String type,
        String actor,
        String source,
        String traceId,
        String correlationId
) {
    public EventoEnvioKafka(
            String eventId,
            String shipmentId,
            String serviceType,
            String status,
            String timestamp,
            String trackingCode,
            String zone,
            double weightKg,
            int packagesCount,
            double price,
            String actor
    ) {
        this(
                eventId,
                shipmentId,
                serviceType,
                status,
                timestamp,
                trackingCode,
                zone,
                weightKg,
                packagesCount,
                price,
                "shipment.status.changed",
                actor,
                "ms-rutaexpress-shipments",
                eventId,
                shipmentId
        );
    }
}
