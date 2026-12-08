package com.rutaexpress.shipments.eventos;

import com.rutaexpress.shipments.configuracion.KafkaProducerConfig;
import com.rutaexpress.shipments.dominio.Envio;
import com.rutaexpress.shipments.dominio.EstadoEnvio;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EnvioEventPublisherTests {

    @Test
    void kafkaProducerConfigAplicaTuningDeBatchSize32KBLinger20msSnappyEIdempotencia() {
        KafkaProducerConfig config = new KafkaProducerConfig("localhost:9092");
        ProducerFactory<String, Object> factory = config.producerFactory();
        Map<String, Object> props = factory.getConfigurationProperties();

        assertThat(props.get(ProducerConfig.BATCH_SIZE_CONFIG)).isEqualTo(32 * 1024);
        assertThat(props.get(ProducerConfig.LINGER_MS_CONFIG)).isEqualTo(20);
        assertThat(props.get(ProducerConfig.COMPRESSION_TYPE_CONFIG)).isEqualTo("snappy");
        assertThat(props.get(ProducerConfig.BUFFER_MEMORY_CONFIG)).isEqualTo(64 * 1024 * 1024);
        assertThat(props.get(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG)).isEqualTo(true);
        assertThat((Integer) props.get(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG))
                .isGreaterThanOrEqualTo(
                        (Integer) props.get(ProducerConfig.LINGER_MS_CONFIG)
                                + (Integer) props.get(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG)
                );

        NewTopic shipmentsTopic = config.shipmentsEventsTopic();
        assertThat(shipmentsTopic.name()).isEqualTo("shipments.events");
        assertThat(shipmentsTopic.numPartitions()).isEqualTo(3);
        assertThat(shipmentsTopic.replicationFactor()).isEqualTo((short) 3);
        assertThat(shipmentsTopic.configs().get("retention.ms")).isEqualTo("604800000");
        assertThat(shipmentsTopic.configs().get("cleanup.policy")).isEqualTo("delete");
        assertThat(shipmentsTopic.configs().get("min.insync.replicas")).isEqualTo("2");

        NewTopic timelineTopic = config.auditTimelineTopic();
        assertThat(timelineTopic.name()).isEqualTo("audit.timeline");
        assertThat(timelineTopic.configs().get("cleanup.policy")).isEqualTo("compact,delete");
        assertThat(timelineTopic.configs().get("retention.ms")).isEqualTo("2592000000");

        KafkaProducerConfig singleBroker = new KafkaProducerConfig("localhost:9092", 1);
        assertThat(singleBroker.shipmentsEventsTopic().configs().get("min.insync.replicas")).isEqualTo("1");
        assertThat(singleBroker.auditTimelineTopic().configs().get("min.insync.replicas")).isEqualTo("1");
    }

    @Test
    @SuppressWarnings("unchecked")
    void publicaEnShipmentsEventsYAuditTimelineConHeadersDeTrazabilidadMdc() throws Exception {
        KafkaTemplate<String, Object> template = mock(KafkaTemplate.class);
        List<ProducerRecord<String, Object>> enviados = new CopyOnWriteArrayList<>();
        when(template.send(any(ProducerRecord.class))).thenAnswer(inv -> {
            ProducerRecord<String, Object> rec = inv.getArgument(0);
            enviados.add(rec);
            return CompletableFuture.<SendResult<String, Object>>completedFuture(null);
        });

        EnvioEventPublisher publisher = new EnvioEventPublisher(template, "shipments.events", "audit.timeline", true);
        Envio envio = new Envio();
        envio.setId("env-corr-1");
        envio.setTrackingCode("RX-CORR1");
        envio.setServiceId(1L);
        envio.setServiceType("EXPRESS");
        envio.setZone("NORTE");
        envio.setRecipientName("Ana");
        envio.setOriginAddress("A");
        envio.setDestinationAddress("B");
        envio.setStatus(EstadoEnvio.ACEPTADO);

        publisher.publicarCambioEstado(envio, "admin@rutaexpress.cl");

        // Esperar brevemente al hilo daemon del ejecutor
        long deadline = System.currentTimeMillis() + 3000;
        while (enviados.size() < 2 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }

        assertThat(enviados).hasSize(2);
        for (ProducerRecord<String, Object> rec : enviados) {
            String corr = new String(rec.headers().lastHeader("X-Correlation-Id").value(), StandardCharsets.UTF_8);
            String trace = new String(rec.headers().lastHeader("X-Trace-Id").value(), StandardCharsets.UTF_8);
            String eventId = new String(rec.headers().lastHeader("X-Event-Id").value(), StandardCharsets.UTF_8);
            assertThat(corr).isEqualTo("env-corr-1");
            assertThat(trace).isNotBlank();
            assertThat(eventId).isNotBlank();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void conKafkaDeshabilitadoNoIntentaEnviarRegistros() {
        KafkaTemplate<String, Object> template = mock(KafkaTemplate.class);
        EnvioEventPublisher publisher = new EnvioEventPublisher(template, "shipments.events", "audit.timeline", false);
        Envio envio = new Envio();
        envio.setTrackingCode("RX-OFF");
        envio.setServiceId(1L);
        envio.setZone("CENTRO");
        envio.setRecipientName("Ana");
        envio.setOriginAddress("A");
        envio.setDestinationAddress("B");
        envio.setStatus(EstadoEnvio.CREADO);

        publisher.publicarCambioEstado(envio);
        verifyNoInteractions(template);
    }

    @Test
    @SuppressWarnings("unchecked")
    void publicarCambioEstadoEsperaAAfterCommitCuandoHayTransaccionActiva() throws Exception {
        KafkaTemplate<String, Object> template = mock(KafkaTemplate.class);
        List<ProducerRecord<String, Object>> enviados = new CopyOnWriteArrayList<>();
        when(template.send(any(ProducerRecord.class))).thenAnswer(inv -> {
            ProducerRecord<String, Object> rec = inv.getArgument(0);
            enviados.add(rec);
            return CompletableFuture.<SendResult<String, Object>>completedFuture(null);
        });

        EnvioEventPublisher publisher = new EnvioEventPublisher(template, "shipments.events", "audit.timeline", true);
        Envio envio = new Envio();
        envio.setId("env-tx-1");
        envio.setTrackingCode("RX-TX1");
        envio.setServiceId(1L);
        envio.setServiceType("ESTANDAR");
        envio.setZone("SUR");
        envio.setRecipientName("Luis");
        envio.setOriginAddress("A");
        envio.setDestinationAddress("B");
        envio.setStatus(EstadoEnvio.EN_RUTA);

        TransactionSynchronizationManager.initSynchronization();
        try {
            publisher.publicarCambioEstado(envio, "despachador@rutaexpress.cl");
            assertThat(enviados).isEmpty();

            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        long deadline = System.currentTimeMillis() + 3000;
        while (enviados.size() < 2 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertThat(enviados).hasSize(2);
    }
}
