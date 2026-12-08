package com.rutaexpress.catalog.viewmodel.request;

import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CapacityReservationViewModel(
    @NotNull(message = "Zone is mandatory")
    ZoneType zone,

    @NotNull(message = "Vehicle type is mandatory")
    VehicleType vehicleType,

    @Min(value = 1, message = "Packages count must be at least 1")
    Integer packagesCount,

    @Positive(message = "Weight must be positive")
    Double weightKg,

    @Positive(message = "Volume must be positive")
    Double volumeM3
) {
    public CapacityReservationViewModel {
        packagesCount = packagesCount != null ? packagesCount : 1;
        weightKg = weightKg != null ? weightKg : 1.0;
        volumeM3 = volumeM3 != null ? volumeM3 : 0.01;
    }
}
