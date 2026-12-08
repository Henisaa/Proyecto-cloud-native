package com.rutaexpress.kafkaadmin;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record EventoOrdenStreamingDto(
    @NotBlank(message = "messageId es obligatorio")
    String messageId,
    @NotBlank(message = "orderId es obligatorio")
    String orderId,
    @Email(message = "customerEmail debe ser un correo válido")
    @NotBlank(message = "customerEmail es obligatorio")
    String customerEmail,
    @Min(value = 1, message = "packages debe ser al menos 1")
    Integer packages,
    @Positive(message = "amount debe ser positivo")
    Double amount,
    String simulateError,
    String correlationId
) {
    public EventoOrdenStreamingDto {
        if (messageId == null) messageId = "";
        if (orderId == null) orderId = "";
        if (customerEmail == null) customerEmail = "";
        if (packages == null) packages = 1;
        if (amount == null) amount = 0.0;
    }
}
