package com.rutaexpress.catalog.viewmodel.request;

import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CapacityCheckRequestViewModel(
    @NotNull(message = "Zone is mandatory")
    ZoneType zone,

    @NotNull(message = "Weight is mandatory")
    @Positive(message = "Weight must be positive")
    Double weightKg,

    @NotNull(message = "Volume is mandatory")
    @Positive(message = "Volume must be positive")
    Double volumeM3,

    VehicleType vehicleType,

    @Min(value = 1, message = "Packages count must be at least 1")
    Integer packagesCount
) {
    public CapacityCheckRequestViewModel {
        packagesCount = packagesCount != null ? packagesCount : 1;
    }
}
