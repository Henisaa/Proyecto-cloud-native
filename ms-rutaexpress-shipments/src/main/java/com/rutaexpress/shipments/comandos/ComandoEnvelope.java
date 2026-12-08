package com.rutaexpress.shipments.comandos;

import java.time.Instant;

/**
 * Envelope común exigido por ms-rutaexpress-notify (validación estricta).
 */
public record ComandoEnvelope<T>(
        String type,
        String eventId,
        Instant timestamp,
        String traceId,
        String correlationId,
        T payload
) {
}
