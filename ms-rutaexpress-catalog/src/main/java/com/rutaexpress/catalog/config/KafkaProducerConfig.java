package com.rutaexpress.catalog.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;

import java.util.HashMap;
import java.util.Map;

@Configuration
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true", matchIfMissing = true)
public class KafkaProducerConfig {

    private final String bootstrapServers;
    private final int replicationFactor;
    private final int partitions;
    private final String retentionMs;
    private final String cleanupPolicy;

    @Autowired
    public KafkaProducerConfig(
        @Value("${spring.kafka.bootstrap-servers:localhost:9092}") String bootstrapServers,
        @Value("${app.kafka.replication-factor:3}") int replicationFactor,
        @Value("${app.kafka.topics.config.partitions:3}") int partitions,
        @Value("${app.kafka.topics.config.retention-ms:604800000}") String retentionMs,
        @Value("${app.kafka.topics.config.cleanup-policy:delete}") String cleanupPolicy
    ) {
        this.bootstrapServers = bootstrapServers;
        this.replicationFactor = replicationFactor;
        this.partitions = partitions;
        this.retentionMs = retentionMs;
        this.cleanupPolicy = cleanupPolicy;
    }

    public KafkaProducerConfig(String bootstrapServers) {
        this(bootstrapServers, 3, 3, "604800000", "delete");
    }

    public KafkaProducerConfig(String bootstrapServers, int replicationFactor) {
        this(bootstrapServers, replicationFactor, 3, "604800000", "delete");
    }

    @Bean
    public ProducerFactory<String, Object> producerFactory() {
        Map<String, Object> configProps = new HashMap<>();
        configProps.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        configProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        configProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JacksonJsonSerializer.class);
        configProps.put(ProducerConfig.ACKS_CONFIG, "all");
        configProps.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        configProps.put(ProducerConfig.RETRIES_CONFIG, 3);
        // delivery.timeout.ms >= linger.ms + request.timeout.ms, o el productor no arranca.
        configProps.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 3000);
        configProps.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5000);
        configProps.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 10000);
        // --- TUNING DE ALTO RENDIMIENTO ---
        configProps.put(ProducerConfig.BATCH_SIZE_CONFIG, 32 * 1024);
        configProps.put(ProducerConfig.LINGER_MS_CONFIG, 20);
        configProps.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "snappy");
        configProps.put(ProducerConfig.BUFFER_MEMORY_CONFIG, 64 * 1024 * 1024);
        configProps.put(JacksonJsonSerializer.ADD_TYPE_INFO_HEADERS, false);
        return new DefaultKafkaProducerFactory<>(configProps);
    }

    @Bean
    public KafkaTemplate<String, Object> kafkaTemplate() {
        return new KafkaTemplate<>(producerFactory());
    }

    @Bean
    public NewTopic catalogEventsTopic() {
        int replicas = Math.max(1, Math.min(3, replicationFactor));
        return TopicBuilder.name("catalog.events")
            .partitions(Math.max(1, partitions))
            .replicas(replicas)
            .config("retention.ms", retentionMs)
            .config("cleanup.policy", cleanupPolicy)
            .config("min.insync.replicas", replicas >= 3 ? "2" : "1")
            .build();
    }
}
