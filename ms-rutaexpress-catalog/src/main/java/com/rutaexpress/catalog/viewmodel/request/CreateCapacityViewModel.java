package com.rutaexpress.catalog.viewmodel.request;

import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateCapacityViewModel(
    @NotNull(message = "Zone is mandatory")
    ZoneType zone,

    @NotNull(message = "Vehicle type is mandatory")
    VehicleType vehicleType,

    @NotNull(message = "Max daily packages is mandatory")
    @Min(value = 1, message = "Max daily packages must be at least 1")
    Integer maxDailyPackages,

    @NotNull(message = "Max weight is mandatory")
    @Positive(message = "Max weight in kg must be greater than 0")
    Double maxWeightKg,

    @NotNull(message = "Max volume is mandatory")
    @Positive(message = "Max volume in m3 must be greater than 0")
    Double maxVolumeM3
) {
}
