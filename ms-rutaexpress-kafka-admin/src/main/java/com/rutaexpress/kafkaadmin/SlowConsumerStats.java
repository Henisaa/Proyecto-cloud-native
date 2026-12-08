package com.rutaexpress.kafkaadmin;

import java.time.Instant;

public record SlowConsumerStats(
    String groupId,
    String topic,
    long delayMs,
    long processedCount,
    Integer lastPartition,
    Long lastOffset,
    String lastKey,
    Instant lastProcessedAt,
    Integer concurrency,
    Integer maxPollRecords
) {
    public SlowConsumerStats {
        if (concurrency == null) concurrency = 3;
        if (maxPollRecords == null) maxPollRecords = 500;
    }
}
