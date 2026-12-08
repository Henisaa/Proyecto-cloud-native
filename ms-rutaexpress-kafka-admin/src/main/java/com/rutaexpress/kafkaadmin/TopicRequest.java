package com.rutaexpress.kafkaadmin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TopicRequest(
    @NotNull
    @Size(max = 249)
    @Pattern(regexp = "(shipments[.]events|audit[.]timeline|catalog[.]events|tutorial-particiones|sensor-topic|ordenes-creadas|rutaexpress[.][a-zA-Z0-9._-]+|[a-zA-Z0-9._-]+[.]DLT)")
    String name,
    @Min(1) @Max(100) Integer partitions,
    @Min(1) @Max(3) Short replicas,
    @Min(60000) @Max(2592000000L) Long retentionMs,
    @Pattern(regexp = "delete|compact|compact,delete") String cleanupPolicy,
    @Min(1048576) Long retentionBytes
) {
    public TopicRequest {
        if (partitions == null) partitions = 3;
        if (replicas == null) replicas = (short) 3;
        if (retentionMs == null) retentionMs = 604800000L;
        if (cleanupPolicy == null) cleanupPolicy = "delete";
    }

    public TopicRequest(String name) {
        this(name, 3, (short) 3, 604800000L, "delete", null);
    }

    public TopicRequest(String name, Integer partitions, Short replicas) {
        this(name, partitions, replicas, 604800000L, "delete", null);
    }

    public TopicRequest(String name, Short replicas) {
        this(name, 3, replicas, 604800000L, "delete", null);
    }

    public TopicRequest(String name, Short replicas, Long retentionMs) {
        this(name, 3, replicas, retentionMs, "delete", null);
    }

    public TopicRequest(String name, Short replicas, Long retentionMs, String cleanupPolicy) {
        this(name, 3, replicas, retentionMs, cleanupPolicy, null);
    }
}
