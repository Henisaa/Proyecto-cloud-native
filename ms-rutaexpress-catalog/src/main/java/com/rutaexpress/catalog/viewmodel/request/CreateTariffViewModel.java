package com.rutaexpress.catalog.viewmodel.request;

import com.rutaexpress.catalog.model.enums.ZoneType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record CreateTariffViewModel(
    @NotNull(message = "Origin zone is mandatory")
    ZoneType originZone,

    @NotNull(message = "Destination zone is mandatory")
    ZoneType destinationZone,

    @NotNull(message = "Base fare is mandatory")
    @PositiveOrZero(message = "Base fare must be positive or zero")
    Double baseFare,

    @NotNull(message = "Per km rate is mandatory")
    @PositiveOrZero(message = "Per km rate must be positive or zero")
    Double perKmRate,

    @NotNull(message = "Per kg rate is mandatory")
    @PositiveOrZero(message = "Per kg rate must be positive or zero")
    Double perKgRate,

    @NotNull(message = "Min fare is mandatory")
    @PositiveOrZero(message = "Min fare must be positive or zero")
    Double minFare
) {
}
