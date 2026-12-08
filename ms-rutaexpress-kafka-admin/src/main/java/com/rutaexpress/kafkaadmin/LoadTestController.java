package com.rutaexpress.kafkaadmin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

/**
 * Generador de Carga (Load Tester) según la Guía de Tuning y Pruebas de Carga:
 * Inunda 'sensor-topic' en paralelo usando la configuración optimizada del productor
 * (batch.size = 32KB, linger.ms = 20ms, compression.type = snappy, buffer.memory = 64MB).
 */
@RestController
@RequestMapping({"/api/test", "/api/kafka/test"})
public class LoadTestController {

    private final Logger logger = LoggerFactory.getLogger(getClass());
    private final Set<String> allowedTestTopics = Set.of("sensor-topic", "tutorial-particiones");

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final SlowConsumer slowConsumer;
    private final KafkaAdminService adminService;

    private final AtomicReference<String> lastTopic = new AtomicReference<>("sensor-topic");
    private final AtomicReference<Integer> lastCount = new AtomicReference<>(0);
    private final AtomicReference<Long> lastDurationMs = new AtomicReference<>(0L);
    private final AtomicReference<Double> lastThroughput = new AtomicReference<>(0.0);
    private final AtomicReference<String> lastSummary = new AtomicReference<>(null);
    private final AtomicReference<Instant> lastExecutedAt = new AtomicReference<>(null);

    private final AtomicBoolean sustainedActive = new AtomicBoolean(false);
    private final AtomicLong sustainedSentCount = new AtomicLong(0L);
    private final AtomicReference<String> sustainedSummary = new AtomicReference<>(null);

    public LoadTestController(
        KafkaTemplate<String, String> kafkaTemplate,
        @Autowired(required = false) SlowConsumer slowConsumer,
        @Autowired(required = false) KafkaAdminService adminService
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.slowConsumer = slowConsumer;
        this.adminService = adminService;
    }

    @GetMapping("/health")
    public String health() {
        return "✓ Load Test Controller está corriendo en puerto 8080";
    }

    @GetMapping("/start")
    public String startLoadTestGet(
        @RequestParam(defaultValue = "10000") int count,
        @RequestParam(defaultValue = "sensor-topic") String topic
    ) {
        return ejecutarCarga(count, topic);
    }

    @PostMapping("/start")
    public LoadTestStatusDto startLoadTestPost(
        @RequestParam(defaultValue = "10000") int count,
        @RequestParam(defaultValue = "sensor-topic") String topic
    ) {
        ejecutarCarga(count, topic);
        return status();
    }

    @GetMapping("/sustained")
    public String sustainedLoadGet(
        @RequestParam(defaultValue = "1000") int messagesPerSecond,
        @RequestParam(defaultValue = "60") int seconds,
        @RequestParam(defaultValue = "sensor-topic") String topic
    ) {
        return iniciarCargaSostenida(messagesPerSecond, seconds, topic);
    }

    @PostMapping("/sustained")
    public LoadTestStatusDto sustainedLoadPost(
        @RequestParam(defaultValue = "1000") int messagesPerSecond,
        @RequestParam(defaultValue = "60") int seconds,
        @RequestParam(defaultValue = "sensor-topic") String topic
    ) {
        iniciarCargaSostenida(messagesPerSecond, seconds, topic);
        return status();
    }

    @GetMapping("/status")
    public LoadTestStatusDto status() {
        Map<String, Object> producerTuning = new LinkedHashMap<>();
        producerTuning.put("batch.size", "32 KB (32768 bytes)");
        producerTuning.put("linger.ms", 20);
        producerTuning.put("compression.type", "snappy");
        producerTuning.put("buffer.memory", "64 MB (67108864 bytes)");
        producerTuning.put("acks", "all");
        producerTuning.put("enable.idempotence", true);

        Map<String, Object> brokerRetention = new LinkedHashMap<>();
        brokerRetention.put("log.retention.hours", 0);
        brokerRetention.put("log.retention.minutes", 5);
        brokerRetention.put("log.retention.bytes", "50 MB (52428800 bytes)");
        brokerRetention.put("log.retention.check.interval.ms", 60000);
        brokerRetention.put("num.network.threads", 8);
        brokerRetention.put("num.io.threads", 8);

        SlowConsumerStats consumerStats = slowConsumer != null
            ? slowConsumer.stats()
            : new SlowConsumerStats(
                "analytics-group",
                "sensor-topic",
                10L,
                0L,
                null,
                null,
                null,
                null,
                3,
                500
            );

        String currentSustainedSummary = sustainedSummary.get();
        Map<String, Object> sustainedLoad = Map.of(
            "active", sustainedActive.get(),
            "sentCount", sustainedSentCount.get(),
            "summary", currentSustainedSummary != null ? currentSustainedSummary : "Sin carga sostenida reciente"
        );

        return new LoadTestStatusDto(
            lastTopic.get(),
            lastCount.get(),
            lastDurationMs.get(),
            lastThroughput.get(),
            lastSummary.get(),
            lastExecutedAt.get(),
            producerTuning,
            brokerRetention,
            consumerStats,
            sustainedLoad
        );
    }

    private String validateTopic(String rawTopic) {
        String clean = rawTopic.trim();
        if (!allowedTestTopics.contains(clean)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tópico de prueba no permitido: " + rawTopic);
        }
        return clean;
    }

    private void ensureTopics() {
        if (adminService != null) {
            try {
                adminService.reconcileTuningAndErrorTopics();
            } catch (Exception ignored) {
            }
        }
    }

    private String ejecutarCarga(int rawCount, String rawTopic) {
        String targetTopic = validateTopic(rawTopic);
        int count = Math.clamp(rawCount, 1, 500_000);
        ensureTopics();

        long startTime = System.currentTimeMillis();
        IntStream.range(0, count).parallel().forEach(i -> {
            String message = "Sensor-Data-" + i + "-Payload-Voluminoso-Para-Llenar-Bytes";
            kafkaTemplate.send(targetTopic, "sensor-" + (i % 5), message);
        });
        long endTime = System.currentTimeMillis();
        long duration = Math.max(1L, endTime - startTime);
        double throughput = count / (duration / 1000.0);
        String summary = String.format(
            "🚀 Carga completada: %d mensajes enviados en %d ms. Throughput: %.2f msg/sec",
            count, duration, throughput
        );

        lastTopic.set(targetTopic);
        lastCount.set(count);
        lastDurationMs.set(duration);
        lastThroughput.set(throughput);
        lastSummary.set(summary);
        lastExecutedAt.set(Instant.now());
        return summary;
    }

    private String iniciarCargaSostenida(int rawRate, int rawSeconds, String rawTopic) {
        String targetTopic = validateTopic(rawTopic);
        int rate = Math.clamp(rawRate, 1, 10_000);
        int durationSec = Math.clamp(rawSeconds, 1, 300);
        if (!sustainedActive.compareAndSet(false, true)) {
            return "Carga sostenida ya en ejecución (" + sustainedSentCount.get() + " mensajes enviados)";
        }

        ensureTopics();
        sustainedSentCount.set(0L);
        String msg = "Carga sostenida iniciada: " + rate + " msg/sec durante " + durationSec + " segundos";
        sustainedSummary.set(msg);

        Thread thread = new Thread(() -> {
            try {
                for (int sec = 0; sec < durationSec; sec++) {
                    long secStart = System.currentTimeMillis();
                    for (int i = 0; i < rate; i++) {
                        String payload = "Sustained-Load-" + i + "-Timestamp-" + System.currentTimeMillis();
                        kafkaTemplate.send(targetTopic, "sensor-" + (i % 5), payload);
                        sustainedSentCount.incrementAndGet();
                    }
                    long elapsed = System.currentTimeMillis() - secStart;
                    if (elapsed < 1000L) {
                        try {
                            Thread.sleep(1000L - elapsed);
                        } catch (InterruptedException ignored) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                    logger.debug("Carga sostenida segundo {}/{} completado", sec + 1, durationSec);
                }
                sustainedSummary.set(
                    "Carga sostenida completada: " + sustainedSentCount.get() + " mensajes enviados en " + durationSec + " s"
                );
            } finally {
                sustainedActive.set(false);
            }
        }, "kafka-sustained-load");
        thread.setDaemon(true);
        thread.start();
        return msg;
    }
}
