package com.rutaexpress.mqadmin;

import jakarta.validation.constraints.NotBlank;

public record CrearExchangeRequest(
        @NotBlank(message = "El nombre del exchange es obligatorio")
        String name,
        /** direct, topic, fanout o headers. */
        String type,
        Boolean durable
) {
    public CrearExchangeRequest {
        if (durable == null) {
            durable = true;
        }
    }
}
