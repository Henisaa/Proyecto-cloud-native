package com.rutaexpress.report;

import com.rutaexpress.report.configuracion.KafkaErrorConfig;
import com.rutaexpress.report.consumidor.EnvioEventoConsumidor;
import com.rutaexpress.report.dominio.SnapshotEnvio;
import com.rutaexpress.report.repositorio.ReporteEnvioRepositorio;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.kafka.config.KafkaListenerEndpointRegistrar;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReportConsumerTests {

    @Test
    @DisplayName("propaga JSON invalido para recuperar mediante DLT")
    void propagaJsonInvalidoParaRecuperarMedianteDlt() {
        EnvioEventoConsumidor consumer = new EnvioEventoConsumidor(
                mock(ReporteEnvioRepositorio.class),
                JsonMapper.builder().findAndAddModules().build()
        );
        assertThrows(Exception.class, () -> consumer.consumirEventoEnvio("invalid-json"));
    }

    @Test
    @DisplayName("valida JSR-380 y maneja idempotencia temporal y lead time de entrega")
    void validaJsr380YManejaIdempotenciaTemporalYLeadTimeDeEntrega() {
        ReporteEnvioRepositorio repo = mock(ReporteEnvioRepositorio.class);
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        EnvioEventoConsumidor consumer = new EnvioEventoConsumidor(
                repo,
                JsonMapper.builder().findAndAddModules().build(),
                validator
        );

        OffsetDateTime creado = OffsetDateTime.parse("2026-10-14T10:00:00Z");
        OffsetDateTime actualizado = OffsetDateTime.parse("2026-10-14T10:45:00Z");
        SnapshotEnvio snapshot = new SnapshotEnvio(
                "env-10", "EXPRESS", "ACEPTADO", creado, null, null, actualizado, null
        );

        when(repo.findById("env-10")).thenReturn(Optional.of(snapshot));

        // Evento antiguo/duplicado debe ignorarse (idempotencia)
        String viejoJson = """
                {"eventId":"e-1","shipmentId":"env-10","serviceType":"EXPRESS","status":"ACEPTADO","timestamp":"2026-10-14T10:15:00Z"}""";
        consumer.consumirEventoEnvio(viejoJson);
        verify(repo, never()).save(any(SnapshotEnvio.class));

        // Evento de entrega posterior actualiza leadTimeMinutes
        String entregadoJson = """
                {"eventId":"e-2","shipmentId":"env-10","serviceType":"EXPRESS","status":"ENTREGADO","timestamp":"2026-10-14T11:00:00Z"}""";
        consumer.consumirEventoEnvio(entregadoJson);
        verify(repo).save(snapshot);
        assertThat(snapshot.getCurrentStatus()).isEqualTo("ENTREGADO");
        assertThat(snapshot.getLeadTimeMinutes()).isEqualByComparingTo("60");
        assertThat(snapshot.getLastEventId()).isEqualTo("e-2");
        assertThat(MDC.get("correlationId")).isNull();

        // Mismo evento con mismo eventId y mismo timestamp se ignora por deduplicación de eventId
        consumer.consumirEventoEnvio(entregadoJson);
        verify(repo, times(1)).save(snapshot);

        // Payload inválido JSR-380 (status en blanco)
        String badJson = """
                {"shipmentId":"env-10","status":""}""";
        assertThrows(ConstraintViolationException.class, () -> consumer.consumirEventoEnvio(badJson));
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("KafkaErrorConfig de report configura validador interceptor MDC y error handler")
    void kafkaErrorConfigDeReportConfiguraValidadorInterceptorMdcYErrorHandler() {
        LocalValidatorFactoryBean validatorBean = mock(LocalValidatorFactoryBean.class);
        KafkaErrorConfig config = new KafkaErrorConfig(validatorBean);
        config.configureKafkaListeners(new KafkaListenerEndpointRegistrar());

        RecordInterceptor<Object, Object> interceptor = config.kafkaMdcRecordInterceptor();
        Consumer<Object, Object> kafkaConsumer = (Consumer<Object, Object>) mock(Consumer.class);
        ConsumerRecord<Object, Object> record = new ConsumerRecord<>("shipments.events", 0, 1L, "env-99", "payload");
        record.headers().add("X-Trace-Id", "trace-99".getBytes(StandardCharsets.UTF_8));

        interceptor.intercept(record, kafkaConsumer);
        assertThat(MDC.get("correlationId")).isEqualTo("trace-99");
        interceptor.afterRecord(record, kafkaConsumer);
        assertThat(MDC.get("correlationId")).isNull();

        KafkaTemplate<Object, Object> template = (KafkaTemplate<Object, Object>) mock(KafkaTemplate.class);
        assertThat(config.kafkaErrorHandler(template)).isNotNull();

        NewTopic dlt = config.shipmentsEventsReportDltTopic(3);
        assertThat(dlt.name()).isEqualTo("shipments.events.report.DLT");
        assertThat(dlt.numPartitions()).isEqualTo(3);
        assertThat(dlt.replicationFactor()).isEqualTo((short) 3);
        assertThat(dlt.configs().get("min.insync.replicas")).isEqualTo("2");

        NewTopic singleDlt = config.shipmentsEventsReportDltTopic(1);
        assertThat(singleDlt.configs().get("min.insync.replicas")).isEqualTo("1");
    }

    @Test
    @DisplayName("consumirRegistro lee header X-Correlation-Id y delega al servicio de dominio")
    void consumirRegistroLeeHeaderXCorrelationIdYDelegaAlServicioDeDominio() {
        ReporteEnvioRepositorio repo = mock(ReporteEnvioRepositorio.class);
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        EnvioEventoConsumidor consumer = new EnvioEventoConsumidor(
                repo,
                JsonMapper.builder().findAndAddModules().build(),
                validator
        );
        when(repo.findById("env-header-1")).thenReturn(Optional.empty());

        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                "shipments.events",
                1,
                42L,
                "env-header-1",
                """
                        {"eventId":"evt-h1","shipmentId":"env-header-1","serviceType":"ESTANDAR","status":"CREADO","timestamp":"2026-10-14T12:00:00Z"}"""
        );
        record.headers().add("X-Correlation-Id", "corr-hdr-42".getBytes(StandardCharsets.UTF_8));

        consumer.consumirRegistro(record);
        verify(repo).save(any(SnapshotEnvio.class));
        assertThat(MDC.get("correlationId")).isNull();
    }
}
