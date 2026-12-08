package com.rutaexpress.report.dominio;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;

public record EnvioEventoKafka(
        @Size(max = 100)
        String eventId,
        @NotBlank(message = "shipmentId es obligatorio")
        String shipmentId,
        String serviceType,
        @NotBlank(message = "status es obligatorio")
        String status,
        OffsetDateTime timestamp,
        String correlationId
) {
}
