package com.rutaexpress.catalog.viewmodel.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponseViewModel<T>(
    boolean success,
    String message,
    T data,
    LocalDateTime timestamp,
    String traceId
) {
    public ApiResponseViewModel(String message, T data) {
        this(true, message, data, LocalDateTime.now(), UUID.randomUUID().toString());
    }
}
