package com.rutaexpress.catalog.viewmodel.request;

import com.rutaexpress.catalog.model.enums.ServiceStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateStatusViewModel(
    @NotNull(message = "Service status is mandatory")
    ServiceStatus status,
    Boolean active
) {
    public UpdateStatusViewModel(ServiceStatus status) {
        this(status, null);
    }
}
