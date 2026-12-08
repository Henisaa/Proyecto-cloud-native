package com.rutaexpress.kafkaadmin;

import jakarta.validation.constraints.NotEmpty;

import java.util.Map;

public record TopicConfigUpdateRequest(
    @NotEmpty Map<String, String> configs
) {
}
