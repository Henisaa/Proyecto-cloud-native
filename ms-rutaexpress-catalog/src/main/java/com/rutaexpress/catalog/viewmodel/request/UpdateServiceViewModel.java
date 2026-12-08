package com.rutaexpress.catalog.viewmodel.request;

import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.ServiceStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record UpdateServiceViewModel(
    @Size(min = 3, max = 100, message = "Name must be between 3 and 100 characters")
    String name,

    @Size(max = 500, message = "Description must not exceed 500 characters")
    String description,

    ServiceCategory category,

    @Min(value = 1, message = "Estimated delivery hours must be at least 1")
    Integer estimatedDeliveryHours,

    @PositiveOrZero(message = "Base price must be positive or zero")
    Double basePrice,

    @PositiveOrZero(message = "Price per km must be positive or zero")
    Double pricePerKm,

    @PositiveOrZero(message = "Price per kg must be positive or zero")
    Double pricePerKg,

    ServiceStatus status,

    Boolean active
) {
}
