package com.rutaexpress.kafkaadmin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record PartitionRequest(
    @NotNull @Min(1) @Max(100) Integer partitions
) {
}
