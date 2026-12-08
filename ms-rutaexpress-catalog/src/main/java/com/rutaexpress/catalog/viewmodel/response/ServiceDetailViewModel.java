package com.rutaexpress.catalog.viewmodel.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.ServiceStatus;

import java.time.LocalDateTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ServiceDetailViewModel(
    long id,
    String code,
    String name,
    String description,
    ServiceCategory category,
    ServiceStatus status,
    int estimatedDeliveryHours,
    double basePrice,
    double pricePerKm,
    double pricePerKg,
    boolean active,
    @JsonProperty("isAvailable") boolean isAvailable,
    int totalDailyCapacity,
    int totalBookedPackages,
    double overallUtilizationPercentage,
    List<CapacityDetailViewModel> capacities,
    List<TariffDetailViewModel> tariffs,
    LocalDateTime createdAt,
    LocalDateTime updatedAt
) {
    public ServiceDetailViewModel {
        capacities = capacities != null ? capacities : List.of();
        tariffs = tariffs != null ? tariffs : List.of();
    }
}
