package com.rutaexpress.mqadmin;

import jakarta.validation.constraints.NotBlank;

/** Cuerpo de POST /api/mq-admin/queues. Los campos opcionales de retención se traducen a argumentos de la cola. */
public record CrearColaRequest(
        @NotBlank(message = "El nombre de la cola es obligatorio")
        String name,
        Boolean durable,
        /** Tiempo de vida de cada mensaje (x-message-ttl), entre 1 s y 30 días. */
        Long ttlMs,
        /** Límite de mensajes (x-max-length), entre 1 y 1.000.000. */
        Integer maxLength,
        /** Tiempo sin consumidores tras el cual RabbitMQ elimina la cola (x-expires). */
        Long expiresMs,
        /** reject-publish (rechaza nuevos) o drop-head (descarta los más antiguos) al alcanzar maxLength. */
        String overflow,
        String deadLetterExchange,
        String deadLetterRoutingKey
) {
    public CrearColaRequest {
        if (durable == null) {
            durable = true;
        }
    }
}
