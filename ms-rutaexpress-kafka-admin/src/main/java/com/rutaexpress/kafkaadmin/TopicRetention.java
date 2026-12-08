package com.rutaexpress.kafkaadmin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record TopicRetention(
    @NotNull @Min(60000) @Max(2592000000L) Long retentionMs,
    @Pattern(regexp = "delete|compact|compact,delete") String cleanupPolicy,
    @Min(1048576) Long retentionBytes
) {
    public TopicRetention {
        if (cleanupPolicy == null) cleanupPolicy = "delete";
    }

    public TopicRetention(Long retentionMs, String cleanupPolicy) {
        this(retentionMs, cleanupPolicy, null);
    }
}
