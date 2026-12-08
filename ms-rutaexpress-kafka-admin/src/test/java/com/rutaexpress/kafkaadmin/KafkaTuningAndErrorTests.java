package com.rutaexpress.kafkaadmin;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.KafkaFuture;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.kafka.config.KafkaListenerEndpointRegistrar;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KafkaTuningAndErrorTests {

    @Test
    void slowConsumerContabilizaMensajesProcesadosYMetadatosDeParticionYOffset() {
        SlowConsumer consumer = new SlowConsumer(1L);
        consumer.listen("Sensor-Data-1", 2, 45L, "sensor-1");
        SlowConsumerStats stats = consumer.stats();

        assertThat(stats.groupId()).isEqualTo("analytics-group");
        assertThat(stats.topic()).isEqualTo("sensor-topic");
        assertThat(stats.processedCount()).isEqualTo(1L);
        assertThat(stats.lastPartition()).isEqualTo(2);
        assertThat(stats.lastOffset()).isEqualTo(45L);
        assertThat(stats.lastKey()).isEqualTo("sensor-1");
        assertThat(stats.lastProcessedAt()).isNotNull();
        assertThat(stats.concurrency()).isEqualTo(3);
        assertThat(stats.maxPollRecords()).isEqualTo(500);
    }

    @Test
    void correlationIdProducerInterceptorInyectaHeaderDesdeMdcYPreservaHeaderExistente() {
        CorrelationIdProducerInterceptor interceptor = new CorrelationIdProducerInterceptor();
        interceptor.configure(new HashMap<>());

        MDC.put("correlationId", "corr-mdc-test");
        try {
            ProducerRecord<String, String> rec = new ProducerRecord<>("sensor-topic", "sensor-0", "data");
            ProducerRecord<String, String> result = interceptor.onSend(rec);
            String headerVal = new String(result.headers().lastHeader("X-Correlation-Id").value(), StandardCharsets.UTF_8);
            assertThat(headerVal).isEqualTo("corr-mdc-test");
        } finally {
            MDC.remove("correlationId");
        }

        ProducerRecord<String, String> recWithHeader = new ProducerRecord<>("sensor-topic", "sensor-1", "data");
        recWithHeader.headers().add("X-Correlation-Id", "fixed-corr".getBytes(StandardCharsets.UTF_8));
        ProducerRecord<String, String> result2 = interceptor.onSend(recWithHeader);
        assertThat(new String(result2.headers().lastHeader("X-Correlation-Id").value(), StandardCharsets.UTF_8))
            .isEqualTo("fixed-corr");
        interceptor.onAcknowledgement(null, null);
        interceptor.close();
    }

    @Test
    @SuppressWarnings("unchecked")
    void loadTestControllerEjecutaCargaParalelaEnSensorTopicYReportaThroughput() throws Exception {
        KafkaTemplate<String, String> template = mock(KafkaTemplate.class);
        SlowConsumer slowConsumer = new SlowConsumer(0L);
        LoadTestController controller = new LoadTestController(template, slowConsumer, null);

        String summary = controller.startLoadTestGet(25, "sensor-topic");
        assertThat(summary).contains("Carga completada: 25 mensajes enviados");
        assertThat(summary).contains("Throughput:");

        verify(template, times(25)).send(eq("sensor-topic"), anyString(), anyString());

        LoadTestStatusDto dto = controller.startLoadTestPost(10, "sensor-topic");
        assertThat(dto.topic()).isEqualTo("sensor-topic");
        assertThat(dto.lastCount()).isEqualTo(10);
        assertThat(dto.producerTuning().get("compression.type")).isEqualTo("snappy");
        assertThat(dto.producerTuning().get("buffer.memory")).isEqualTo("64 MB (67108864 bytes)");
        assertThat(dto.brokerRetention().get("log.retention.minutes")).isEqualTo(5);
        assertThat(dto.brokerRetention().get("num.network.threads")).isEqualTo(8);
        assertThat(dto.brokerRetention().get("num.io.threads")).isEqualTo(8);

        assertThat(controller.health()).contains("Load Test Controller");

        String tutorialSummary = controller.startLoadTestGet(5, "tutorial-particiones");
        assertThat(tutorialSummary).contains("Carga completada: 5 mensajes enviados");
        verify(template, times(5)).send(eq("tutorial-particiones"), anyString(), anyString());

        assertThatThrownBy(() -> controller.startLoadTestGet(5, "topico-no-permitido"))
            .isInstanceOf(ResponseStatusException.class);

        String sustainedMsg = controller.sustainedLoadGet(3, 1, "sensor-topic");
        assertThat(sustainedMsg).contains("Carga sostenida iniciada: 3 msg/sec durante 1 segundos");
        long deadline = System.currentTimeMillis() + 3000;
        while (Boolean.TRUE.equals(controller.status().sustainedLoad().get("active")) && System.currentTimeMillis() < deadline) {
            Thread.sleep(25);
        }
        verify(template, atLeast(3)).send(eq("sensor-topic"), anyString(), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void kafkaErrorHandlingServiceCubreValidacionJsr380PoisonPillBackoffTransitorioIdempotenciaYReprocesamientoDlt() {
        KafkaTemplate<String, String> template = mock(KafkaTemplate.class);
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        KafkaErrorHandlingService service = new KafkaErrorHandlingService(template, validator);

        // 1. Válido + Idempotencia duplicado
        Map<String, Object> rValid = service.simularEscenario(
            new SimulacionErrorRequest("valido", "m-100", "ORD-100", null, null, null)
        );
        assertThat(((Map<?, ?>) rValid.get("result")).get("status")).isEqualTo("PROCESSED");

        Map<String, Object> rDup = service.simularEscenario(new SimulacionErrorRequest("duplicado"));
        assertThat(((Map<?, ?>) rDup.get("result")).get("status")).isEqualTo("DUPLICATE_IGNORED");

        // 2. Payload inválido (JSR-380 -> DLT)
        Map<String, Object> rInvalid = service.simularEscenario(new SimulacionErrorRequest("payload-invalido"));
        assertThat(((Map<?, ?>) rInvalid.get("result")).get("status")).isEqualTo("SENT_TO_DLT");
        assertThat(((Map<?, ?>) rInvalid.get("result")).get("reason")).isEqualTo("ValidationException");

        // 3. Poison pill (JSON corrupto -> DLT)
        Map<String, Object> rPoison = service.simularEscenario(new SimulacionErrorRequest("poison-pill"));
        assertThat(((Map<?, ?>) rPoison.get("result")).get("status")).isEqualTo("SENT_TO_DLT");
        assertThat(((Map<?, ?>) rPoison.get("result")).get("reason")).isEqualTo("DeserializationException");

        // 4. Error transitorio (2 reintentos + recuperación)
        Map<String, Object> rTrans = service.simularEscenario(
            new SimulacionErrorRequest("error-transitorio", "m-trans-1", null, null, null, null)
        );
        assertThat(((Map<?, ?>) rTrans.get("result")).get("status")).isEqualTo("PROCESSED");

        // 5. Error definitivo (-> DLT)
        Map<String, Object> rPerm = service.simularEscenario(
            new SimulacionErrorRequest("error-definitivo-dlt", "m-perm-1", null, null, null, null)
        );
        assertThat(((Map<?, ?>) rPerm.get("result")).get("status")).isEqualTo("SENT_TO_DLT");
        assertThat(((Map<?, ?>) rPerm.get("result")).get("reason")).isEqualTo("MaxAttemptsExhausted");

        // Verificar DLT acumulada y reprocesamiento completo
        List<DeadLetterMensajeDto> dltBefore = service.listarDlt();
        assertThat(dltBefore).hasSize(3);

        Map<String, Object> reprocessed = service.reprocesarDlt(null);
        assertThat(reprocessed.get("reprocessedCount")).isEqualTo(3);

        ErrorHandlingStateDto state = service.estado();
        assertThat(state.totalProcessed()).isGreaterThanOrEqualTo(5);
        assertThat(state.totalDuplicatesIgnored()).isGreaterThanOrEqualTo(1);
        assertThat(state.totalRetries()).isGreaterThanOrEqualTo(5);
        assertThat(state.totalSentToDlt()).isEqualTo(3);
        assertThat(state.totalReprocessed()).isEqualTo(3);
        assertThat(state.contextualLogs()).isNotEmpty();
    }

    @Test
    void kafkaErrorHandlingServiceConsumidorRealLanzaExcepcionesEnFallosYConsumeDlt() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        KafkaErrorHandlingService service = new KafkaErrorHandlingService(null, validator);

        assertThatThrownBy(() ->
            service.consumirOrden(new ConsumerRecord<>("ordenes-creadas", 0, 0L, "k1", "{corrupt"))
        ).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() ->
            service.consumirOrden(new ConsumerRecord<>(
                "ordenes-creadas",
                0,
                1L,
                "k2",
                """
                    {"messageId":"","orderId":"","customerEmail":"bad","packages":0,"amount":-1}
                    """
            ))
        ).isInstanceOf(ConstraintViolationException.class);

        ConsumerRecord<String, String> dltRecord = new ConsumerRecord<>("ordenes-creadas.DLT", 0, 0L, "k1", "{corrupt");
        dltRecord.headers().add("X-Correlation-Id", "corr-dlt-1".getBytes(StandardCharsets.UTF_8));
        service.consumirDlt(
            dltRecord,
            "DeserializationException".getBytes(StandardCharsets.UTF_8),
            "JSON invalido".getBytes(StandardCharsets.UTF_8),
            "stacktrace".getBytes(StandardCharsets.UTF_8)
        );
        assertThat(service.listarDlt()).hasSize(1);
        String firstDltId = service.listarDlt().getFirst().dltId();
        assertThat(service.reprocesarDlt(firstDltId).get("reprocessedCount")).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void kafkaAdminServiceReconciliaTopicosDeTuningYErroresYAdmiteAnalyticsGroup() throws Exception {
        AdminClient admin = mock(AdminClient.class, RETURNS_DEEP_STUBS);
        when(admin.listTopics().names()).thenReturn(KafkaFuture.completedFuture(
            Set.of("sensor-topic", "ordenes-creadas", "ordenes-creadas.DLT", "catalog.events.audit.DLT")
        ));
        when(admin.listConsumerGroupOffsets("analytics-group").partitionsToOffsetAndMetadata())
            .thenReturn(KafkaFuture.completedFuture(Map.of()));
        when(admin.listConsumerGroupOffsets("error-handling-group").partitionsToOffsetAndMetadata())
            .thenReturn(KafkaFuture.completedFuture(Map.of()));

        KafkaAdminService service = new KafkaAdminService(admin, (short) 3, 2L);
        assertThat(service.reconcileTuningAndErrorTopics())
            .containsExactly("catalog.events.audit.DLT", "ordenes-creadas", "ordenes-creadas.DLT", "sensor-topic");
        assertThat(service.lag("analytics-group")).isEmpty();
        assertThat(service.lag("error-handling-group")).isEmpty();

        KafkaClientConfig clientConfig = new KafkaClientConfig(new LocalValidatorFactoryBean());
        clientConfig.configureKafkaListeners(new KafkaListenerEndpointRegistrar());
        Map<String, Object> producerProps = clientConfig.producerFactory("localhost:9092").getConfigurationProperties();
        assertThat(producerProps.get(ProducerConfig.BATCH_SIZE_CONFIG)).isEqualTo(32 * 1024);
        assertThat(producerProps.get(ProducerConfig.LINGER_MS_CONFIG)).isEqualTo(20);
        assertThat(producerProps.get(ProducerConfig.COMPRESSION_TYPE_CONFIG)).isEqualTo("snappy");
        assertThat(producerProps.get(ProducerConfig.BUFFER_MEMORY_CONFIG)).isEqualTo(64 * 1024 * 1024);

        RecordInterceptor<Object, Object> interceptor = clientConfig.kafkaMdcRecordInterceptor();
        Consumer<Object, Object> kafkaConsumer = mock(Consumer.class);
        ConsumerRecord<Object, Object> record = new ConsumerRecord<>("sensor-topic", 0, 1L, "sensor-0", "val");
        interceptor.intercept(record, kafkaConsumer);
        assertThat(MDC.get("correlationId")).isEqualTo("sensor-0");
        interceptor.afterRecord(record, kafkaConsumer);
        assertThat(MDC.get("correlationId")).isNull();

        KafkaTemplate<String, String> template = mock(KafkaTemplate.class);
        assertThat(clientConfig.kafkaErrorHandler(template)).isNotNull();
    }
}
