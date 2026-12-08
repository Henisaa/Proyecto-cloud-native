package com.rutaexpress.catalog.config;

import com.rutaexpress.catalog.event.CatalogEventPublisher;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class KafkaProducerConfigTests {

    @Test
    @DisplayName("KafkaProducerConfig aplica tuning de batch size 32KB, linger 20ms, snappy, buffer 64MB e idempotencia")
    void kafkaProducerConfigAplicaTuning() {
        KafkaProducerConfig config = new KafkaProducerConfig("localhost:9092");
        Map<String, Object> props = config.producerFactory().getConfigurationProperties();

        assertThat(props.get(ProducerConfig.BATCH_SIZE_CONFIG)).isEqualTo(32 * 1024);
        assertThat(props.get(ProducerConfig.LINGER_MS_CONFIG)).isEqualTo(20);
        assertThat(props.get(ProducerConfig.COMPRESSION_TYPE_CONFIG)).isEqualTo("snappy");
        assertThat(props.get(ProducerConfig.BUFFER_MEMORY_CONFIG)).isEqualTo(64 * 1024 * 1024);
        assertThat(props.get(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG)).isEqualTo(true);

        NewTopic topic = config.catalogEventsTopic();
        assertThat(topic.name()).isEqualTo("catalog.events");
        assertThat(topic.numPartitions()).isEqualTo(3);
        assertThat(topic.replicationFactor()).isEqualTo((short) 3);
        assertThat(topic.configs().get("retention.ms")).isEqualTo("604800000");
        assertThat(topic.configs().get("cleanup.policy")).isEqualTo("delete");
        assertThat(topic.configs().get("min.insync.replicas")).isEqualTo("2");

        NewTopic single = new KafkaProducerConfig("localhost:9092", 1).catalogEventsTopic();
        assertThat(single.configs().get("min.insync.replicas")).isEqualTo("1");
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("CatalogEventPublisher envia ProducerRecord con headers de trazabilidad y respeta flag deshabilitado")
    void catalogEventPublisherEnviaHeadersYRespetaFlagDeshabilitado() {
        KafkaTemplate<String, Object> template = mock(KafkaTemplate.class);
        List<ProducerRecord<String, Object>> records = new ArrayList<>();
        when(template.send(any(ProducerRecord.class))).thenAnswer(inv -> {
            ProducerRecord<String, Object> rec = inv.getArgument(0);
            records.add(rec);
            return CompletableFuture.<SendResult<String, Object>>completedFuture(null);
        });

        CatalogEventPublisher publisher = new CatalogEventPublisher(template, "catalog.events", true);
        publisher.publishServiceCreated(10L, "EXPRESS", "Envío Express", "EXPRESS", 5000.0, 12);
        publisher.publishCapacityUpdated(10L, 1L, "URBAN_CENTER", "VAN", 50, 10, 40);

        assertThat(records).hasSize(2);
        assertThat(records.get(0).topic()).isEqualTo("catalog.events");
        assertThat(records.get(0).key()).isEqualTo("EXPRESS");
        assertThat(new String(records.get(0).headers().lastHeader("X-Correlation-Id").value(), StandardCharsets.UTF_8))
            .isEqualTo("EXPRESS");
        assertThat(new String(records.get(0).headers().lastHeader("X-Trace-Id").value(), StandardCharsets.UTF_8))
            .isNotBlank();
        assertThat(new String(records.get(0).headers().lastHeader("X-Event-Id").value(), StandardCharsets.UTF_8))
            .isNotBlank();

        KafkaTemplate<String, Object> disabledTemplate = mock(KafkaTemplate.class);
        CatalogEventPublisher disabledPublisher = new CatalogEventPublisher(disabledTemplate, "catalog.events", false);
        disabledPublisher.publishServiceUpdated(10L, "EXPRESS", "ACTIVE", true);
        verifyNoInteractions(disabledTemplate);
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("CatalogEventPublisher publica solo despues del commit cuando hay transaccion activa")
    void catalogEventPublisherPublicaSoloDespuesDelCommit() throws InterruptedException {
        KafkaTemplate<String, Object> template = mock(KafkaTemplate.class);
        List<ProducerRecord<String, Object>> records = new ArrayList<>();
        when(template.send(any(ProducerRecord.class))).thenAnswer(inv -> {
            ProducerRecord<String, Object> rec = inv.getArgument(0);
            records.add(rec);
            return CompletableFuture.<SendResult<String, Object>>completedFuture(null);
        });

        CatalogEventPublisher publisher = new CatalogEventPublisher(template, "catalog.events", true);
        TransactionSynchronizationManager.initSynchronization();
        try {
            publisher.publishTariffUpdated(10L, 5L, "URBAN_CENTER", "RURAL", 3500.0, 200.0, 300.0, 4000.0);
            // Antes del commit no se debe haber enviado a Kafka
            assertThat(records).isEmpty();

            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        long deadline = System.currentTimeMillis() + 3000;
        while (records.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertThat(records).hasSize(1);
        assertThat(records.get(0).key()).isEqualTo("tariff-5");
    }
}
