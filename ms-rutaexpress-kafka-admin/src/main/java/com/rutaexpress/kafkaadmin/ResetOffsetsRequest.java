package com.rutaexpress.kafkaadmin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ResetOffsetsRequest(
    @NotBlank String topic,
    @Pattern(regexp = "earliest|latest") String strategy
) {
    public ResetOffsetsRequest {
        if (strategy == null) strategy = "earliest";
    }
}
