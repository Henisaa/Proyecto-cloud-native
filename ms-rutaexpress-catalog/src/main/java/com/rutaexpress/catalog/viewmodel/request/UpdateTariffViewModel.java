package com.rutaexpress.catalog.viewmodel.request;

import jakarta.validation.constraints.PositiveOrZero;

public record UpdateTariffViewModel(
    @PositiveOrZero(message = "Base fare must be positive or zero")
    Double baseFare,

    @PositiveOrZero(message = "Per km rate must be positive or zero")
    Double perKmRate,

    @PositiveOrZero(message = "Per kg rate must be positive or zero")
    Double perKgRate,

    @PositiveOrZero(message = "Min fare must be positive or zero")
    Double minFare,

    Boolean active
) {
}
