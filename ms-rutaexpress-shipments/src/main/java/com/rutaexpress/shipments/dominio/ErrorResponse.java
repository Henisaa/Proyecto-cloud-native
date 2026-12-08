package com.rutaexpress.shipments.dominio;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record ErrorResponse(
        boolean success,
        int status,
        String error,
        String message,
        /** Mismo texto en el campo estándar de ProblemDetail, para que los clientes lean ambos formatos. */
        String detail,
        String path,
        Instant timestamp,
        Map<String, String> validationErrors,
        String correlationId,
        String type,
        String title,
        String instance,
        Map<String, String> errors
) {
    public static ErrorResponse of(int status, String error, String message, String path) {
        return new ErrorResponse(
                false,
                status,
                error,
                message,
                message,
                path,
                Instant.now(),
                null,
                UUID.randomUUID().toString(),
                "about:blank",
                error,
                path,
                null
        );
    }

    public static ErrorResponse withValidationErrors(
            int status,
            String error,
            String message,
            String path,
            Map<String, String> validationErrors
    ) {
        return new ErrorResponse(
                false,
                status,
                error,
                message,
                message,
                path,
                Instant.now(),
                validationErrors,
                UUID.randomUUID().toString(),
                "about:blank",
                error,
                path,
                validationErrors
        );
    }

    public static ErrorResponse withCorrelationId(
            int status,
            String error,
            String message,
            String path,
            String correlationId
    ) {
        return new ErrorResponse(
                false,
                status,
                error,
                message,
                message,
                path,
                Instant.now(),
                null,
                correlationId,
                "about:blank",
                error,
                path,
                null
        );
    }
}
