package com.rutaexpress.catalog.viewmodel.request;

import com.rutaexpress.catalog.model.enums.ServiceCategory;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record CreateServiceViewModel(
    @NotBlank(message = "Service code is mandatory")
    @Size(min = 3, max = 50, message = "Code must be between 3 and 50 characters")
    String code,

    @NotBlank(message = "Service name is mandatory")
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
    Double pricePerKg
) {
    public CreateServiceViewModel {
        category = category != null ? category : ServiceCategory.STANDARD;
        estimatedDeliveryHours = estimatedDeliveryHours != null ? estimatedDeliveryHours : 24;
        basePrice = basePrice != null ? basePrice : 0.0;
        pricePerKm = pricePerKm != null ? pricePerKm : 0.0;
        pricePerKg = pricePerKg != null ? pricePerKg : 0.0;
    }

    public CreateServiceViewModel(String code, String name, ServiceCategory category) {
        this(code, name, null, category, 24, 0.0, 0.0, 0.0);
    }
}
