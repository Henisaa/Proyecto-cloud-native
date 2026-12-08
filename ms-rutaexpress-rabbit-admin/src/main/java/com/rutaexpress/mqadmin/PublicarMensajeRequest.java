package com.rutaexpress.mqadmin;

import jakarta.validation.constraints.NotNull;

public record PublicarMensajeRequest(
        String routingKey,
        @NotNull(message = "El cuerpo del mensaje es obligatorio")
        String body
) {
    public PublicarMensajeRequest {
        if (routingKey == null) {
            routingKey = "";
        }
    }
}
