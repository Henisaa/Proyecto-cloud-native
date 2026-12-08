package com.rutaexpress.catalog.viewmodel.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;

public record UpdateCapacityViewModel(
    @Min(value = 1, message = "Max daily packages must be at least 1")
    Integer maxDailyPackages,

    @Min(value = 0, message = "Current booked packages cannot be negative")
    Integer currentBookedPackages,

    @Positive(message = "Max weight in kg must be greater than 0")
    Double maxWeightKg,

    @Positive(message = "Max volume in m3 must be greater than 0")
    Double maxVolumeM3,

    Boolean active
) {
}
