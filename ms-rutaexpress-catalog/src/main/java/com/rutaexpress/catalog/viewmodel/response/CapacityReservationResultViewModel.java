package com.rutaexpress.catalog.viewmodel.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CapacityReservationResultViewModel(
    long serviceId,
    long capacityId,
    ZoneType zone,
    VehicleType vehicleType,
    int packagesReserved,
    int remainingCapacity,
    boolean success,
    String message
) {
}
