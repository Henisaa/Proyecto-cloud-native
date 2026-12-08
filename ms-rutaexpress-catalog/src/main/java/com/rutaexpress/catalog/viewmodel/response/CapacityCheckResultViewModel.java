package com.rutaexpress.catalog.viewmodel.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CapacityCheckResultViewModel(
    long serviceId,
    String serviceCode,
    ZoneType zone,
    boolean available,
    VehicleType vehicleTypeSelected,
    int remainingSlots,
    double maxWeightAllowedKg,
    double maxVolumeAllowedM3,
    String message
) {
}
