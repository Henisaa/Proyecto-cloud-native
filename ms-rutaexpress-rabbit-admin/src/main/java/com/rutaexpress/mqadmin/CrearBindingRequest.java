package com.rutaexpress.mqadmin;

import jakarta.validation.constraints.NotBlank;

public record CrearBindingRequest(
        @NotBlank(message = "El exchange de origen es obligatorio")
        String source,
        @NotBlank(message = "El destino es obligatorio")
        String destination,
        /** queue o exchange. */
        String destinationType,
        String routingKey
) {
    public CrearBindingRequest {
        if (destinationType == null) {
            destinationType = "queue";
        }
        if (routingKey == null) {
            routingKey = "";
        }
    }
}
