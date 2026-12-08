package com.rutaexpress.kafkaadmin;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Consumidor con Retardo Simulado (Guía Tuning y Pruebas de Carga):
 * Simula procesamiento pesado (10ms por mensaje = máx ~100 mensajes/segundo por hilo)
 * con 3 hilos concurrentes para las 3 particiones de 'sensor-topic'
 * para observar Consumer Lag en el grupo 'analytics-group'.
 */
@Service
public class SlowConsumer {

    private final long delayMs;
    private final int concurrency;
    private final int maxPollRecords;

    private final AtomicLong processedCount = new AtomicLong(0);
    private final AtomicReference<Integer> lastPartition = new AtomicReference<>(null);
    private final AtomicReference<Long> lastOffset = new AtomicReference<>(null);
    private final AtomicReference<String> lastKey = new AtomicReference<>(null);
    private final AtomicReference<Instant> lastProcessedAt = new AtomicReference<>(null);

    @Autowired
    public SlowConsumer(
        @Value("${app.kafka.tuning.slow-consumer-delay-ms:10}") long delayMs,
        @Value("${app.kafka.tuning.slow-consumer-concurrency:3}") int concurrency,
        @Value("${spring.kafka.consumer.max-poll-records:500}") int maxPollRecords
    ) {
        this.delayMs = delayMs;
        this.concurrency = concurrency;
        this.maxPollRecords = maxPollRecords;
    }

    public SlowConsumer(long delayMs) {
        this(delayMs, 3, 500);
    }

    @KafkaListener(
        topics = "sensor-topic",
        groupId = "analytics-group",
        concurrency = "${app.kafka.tuning.slow-consumer-concurrency:3}"
    )
    public void listen(
        @Payload String message,
        @Header(name = KafkaHeaders.RECEIVED_PARTITION, required = false) Integer partition,
        @Header(name = KafkaHeaders.OFFSET, required = false) Long offset,
        @Header(name = KafkaHeaders.RECEIVED_KEY, required = false) String key
    ) {
        if (delayMs > 0) {
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        processedCount.incrementAndGet();
        lastPartition.set(partition);
        lastOffset.set(offset);
        lastKey.set(key);
        lastProcessedAt.set(Instant.now());
    }

    public SlowConsumerStats stats() {
        return new SlowConsumerStats(
            "analytics-group",
            "sensor-topic",
            delayMs,
            processedCount.get(),
            lastPartition.get(),
            lastOffset.get(),
            lastKey.get(),
            lastProcessedAt.get(),
            concurrency,
            maxPollRecords
        );
    }
}
