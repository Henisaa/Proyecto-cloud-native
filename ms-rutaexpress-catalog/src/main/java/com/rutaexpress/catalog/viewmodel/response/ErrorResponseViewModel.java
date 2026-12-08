package com.rutaexpress.catalog.viewmodel.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponseViewModel(
    boolean success,
    int status,
    String error,
    String message,
    String path,
    LocalDateTime timestamp,
    Map<String, String> validationErrors,
    String type,
    String title,
    String detail,
    String instance,
    Map<String, String> errors,
    String correlationId
) {
    public ErrorResponseViewModel(int status, String error, String message, String path) {
        this(
            false,
            status,
            error,
            message,
            path,
            LocalDateTime.now(),
            null,
            "about:blank",
            error,
            message,
            path,
            null,
            UUID.randomUUID().toString()
        );
    }

    public ErrorResponseViewModel(
        int status,
        String error,
        String message,
        String path,
        Map<String, String> validationErrors
    ) {
        this(
            false,
            status,
            error,
            message,
            path,
            LocalDateTime.now(),
            validationErrors,
            "about:blank",
            error,
            message,
            path,
            validationErrors,
            UUID.randomUUID().toString()
        );
    }
}
