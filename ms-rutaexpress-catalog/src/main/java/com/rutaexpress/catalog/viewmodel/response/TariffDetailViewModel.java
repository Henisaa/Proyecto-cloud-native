package com.rutaexpress.catalog.viewmodel.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.rutaexpress.catalog.model.enums.ZoneType;

import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TariffDetailViewModel(
    long id,
    ZoneType originZone,
    ZoneType destinationZone,
    double baseFare,
    double perKmRate,
    double perKgRate,
    double minFare,
    boolean active,
    LocalDateTime updatedAt
) {
}
