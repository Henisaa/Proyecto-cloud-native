package com.rutaexpress.catalog.viewmodel.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.ServiceStatus;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ServiceSummaryViewModel(
    long id,
    String code,
    String name,
    ServiceCategory category,
    ServiceStatus status,
    int estimatedDeliveryHours,
    double basePrice,
    boolean active,
    int availableCapacitiesCount
) {
}
