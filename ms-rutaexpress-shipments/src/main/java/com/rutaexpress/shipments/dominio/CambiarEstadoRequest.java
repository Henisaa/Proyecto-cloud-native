package com.rutaexpress.shipments.dominio;

import jakarta.validation.constraints.NotBlank;

public record CambiarEstadoRequest(
        @NotBlank(message = "status es obligatorio")
        String status
) {
    public CambiarEstadoRequest {
        status = status != null ? status : "";
    }
}
