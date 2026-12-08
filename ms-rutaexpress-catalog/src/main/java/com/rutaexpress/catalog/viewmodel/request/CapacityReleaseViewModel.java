package com.rutaexpress.catalog.viewmodel.request;

import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CapacityReleaseViewModel(
    @NotNull(message = "Zone is mandatory")
    ZoneType zone,

    @NotNull(message = "Vehicle type is mandatory")
    VehicleType vehicleType,

    @Min(value = 1, message = "Packages count must be at least 1")
    Integer packagesCount
) {
    public CapacityReleaseViewModel {
        packagesCount = packagesCount != null ? packagesCount : 1;
    }
}
