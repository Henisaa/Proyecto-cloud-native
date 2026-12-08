package com.rutaexpress.kafkaadmin;

import java.time.Instant;
import java.util.Map;

public record LoadTestStatusDto(
    String topic,
    int lastCount,
    long lastDurationMs,
    double lastThroughputMsgSec,
    String lastSummary,
    Instant executedAt,
    Map<String, Object> producerTuning,
    Map<String, Object> brokerRetention,
    SlowConsumerStats slowConsumer,
    Map<String, Object> sustainedLoad
) {
    public LoadTestStatusDto {
        if (sustainedLoad == null) sustainedLoad = Map.of();
    }
}
