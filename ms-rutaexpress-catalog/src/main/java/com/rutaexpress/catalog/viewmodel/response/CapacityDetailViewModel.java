package com.rutaexpress.catalog.viewmodel.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;

import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CapacityDetailViewModel(
    long id,
    ZoneType zone,
    VehicleType vehicleType,
    int maxDailyPackages,
    int currentBookedPackages,
    int availablePackages,
    double utilizationPercentage,
    @JsonProperty("isFull") boolean isFull,
    double maxWeightKg,
    double maxVolumeM3,
    boolean active,
    LocalDateTime updatedAt
) {
}
