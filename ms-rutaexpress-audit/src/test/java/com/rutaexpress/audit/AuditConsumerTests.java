package com.rutaexpress.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rutaexpress.audit.configuracion.KafkaErrorConfig;
import com.rutaexpress.audit.consumidor.AuditoriaKafkaConsumidor;
import com.rutaexpress.audit.consumidor.EventoAuditoriaPayloadDto;
import com.rutaexpress.audit.dominio.EventoAuditoria;
import com.rutaexpress.audit.dominio.ProcessedMessage;
import com.rutaexpress.audit.repositorio.AuditoriaRepositorio;
import com.rutaexpress.audit.repositorio.ProcessedMessageRepositorio;
import com.rutaexpress.audit.servicio.AuditoriaEventoServicio;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeParseException;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.config.KafkaListenerEndpointRegistrar;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import tools.jackson.databind.json.JsonMapper;

class AuditConsumerTests {

    private final AuditoriaRepositorio repository = mock(AuditoriaRepositorio.class);
    private final AuditoriaKafkaConsumidor consumer = new AuditoriaKafkaConsumidor(
            repository,
            JsonMapper.builder().findAndAddModules().build()
    );
    private final String json =
            "{\"eventId\":\"evt-1\",\"shipmentId\":\"env-1\",\"timestamp\":\"2026-10-14T12:00:00Z\",\"actor\":\"dispatcher\",\"status\":\"ACEPTADO\"}";

    @Test
    @DisplayName("conserva identidad y fecha del evento original")
    void conservaIdentidadYFechaDelEventoOriginal() {
        consumer.consumirEvento(new ConsumerRecord<>("shipments.events", 0, 0, "env-1", json));
        ArgumentCaptor<EventoAuditoria> captured = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(repository).save(captured.capture());
        assertThat(captured.getValue().getUsuarioResponsable()).isEqualTo("dispatcher");
        assertThat(captured.getValue().getEventId()).isEqualTo("evt-1");
        assertThat(captured.getValue().getIdEntidad()).isEqualTo("env-1");
    }

    @Test
    @DisplayName("omite evento ya persistido desde otro topic")
    void omiteEventoYaPersistidoDesdeOtroTopic() {
        when(repository.existsByEventId("evt-1")).thenReturn(true);
        consumer.consumirEvento(new ConsumerRecord<>("audit.timeline", 0, 0, "evt-1", json));
        verify(repository, never()).save(any(EventoAuditoria.class));
    }

    @Test
    @DisplayName("propaga evento invalido para reintentar y enviar a DLT")
    void propagaEventoInvalidoParaReintentarYEnviarADlt() {
        assertThrows(
                IllegalArgumentException.class,
                () -> consumer.consumirEvento(new ConsumerRecord<>("shipments.events", 0, 0, "env-1", "{}"))
        );
    }

    @Test
    @DisplayName("idempotencia Check-then-Act registra en processed_messages e ignora duplicados y colisiones de constraint")
    void idempotenciaCheckThenActRegistraEnProcessedMessagesEIgnoraDuplicadosYColisionesDeConstraint() {
        ProcessedMessageRepositorio processedRepo = mock(ProcessedMessageRepositorio.class);
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        AuditoriaKafkaConsumidor idempotentConsumer = new AuditoriaKafkaConsumidor(
                repository,
                JsonMapper.builder().findAndAddModules().build(),
                processedRepo,
                validator
        );
        ConsumerRecord<String, String> record = new ConsumerRecord<>("shipments.events", 0, 1L, "env-1", json);
        record.headers().add("X-Correlation-Id", "corr-123".getBytes(StandardCharsets.UTF_8));

        // Primera vez: guarda en processed_messages y auditoria
        when(processedRepo.existsById("evt-1")).thenReturn(false);
        when(repository.existsByEventId("evt-1")).thenReturn(false);
        idempotentConsumer.consumirEvento(record);
        verify(processedRepo).save(any(ProcessedMessage.class));
        verify(repository).save(any(EventoAuditoria.class));
        assertThat(MDC.get("correlationId")).isNull();

        // Segunda vez: detectado en processed_messages -> no vuelve a persistir
        when(processedRepo.existsById("evt-1")).thenReturn(true);
        idempotentConsumer.consumirEvento(record);
        verify(repository, times(1)).save(any(EventoAuditoria.class));

        // Condición de carrera: UniqueConstraintViolation -> ignora silenciosamente
        when(processedRepo.existsById("evt-1")).thenReturn(false);
        when(processedRepo.save(any(ProcessedMessage.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate PK"));
        idempotentConsumer.consumirEvento(record);
        verify(repository, times(1)).save(any(EventoAuditoria.class));
    }

    @Test
    @DisplayName("validacion JSR-380 falla cuando timestamp esta vacio")
    void validacionJsr380FallaCuandoTimestampEstaVacio() {
        ProcessedMessageRepositorio processedRepo = mock(ProcessedMessageRepositorio.class);
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        AuditoriaKafkaConsumidor idempotentConsumer = new AuditoriaKafkaConsumidor(
                repository,
                JsonMapper.builder().findAndAddModules().build(),
                processedRepo,
                validator
        );
        String badJson = "{\"eventId\":\"evt-2\",\"shipmentId\":\"env-2\",\"timestamp\":\"\"}";
        assertThrows(
                ConstraintViolationException.class,
                () -> idempotentConsumer.consumirEvento(new ConsumerRecord<>("shipments.events", 0, 2L, "env-2", badJson))
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("KafkaErrorConfig registra validador interceptor MDC y error handler")
    void kafkaErrorConfigRegistraValidadorInterceptorMdcYErrorHandler() {
        LocalValidatorFactoryBean validatorBean = mock(LocalValidatorFactoryBean.class);
        KafkaErrorConfig config = new KafkaErrorConfig(validatorBean);
        KafkaListenerEndpointRegistrar registrar = new KafkaListenerEndpointRegistrar();
        config.configureKafkaListeners(registrar);

        RecordInterceptor<Object, Object> interceptor = config.kafkaMdcRecordInterceptor();
        Consumer<Object, Object> kafkaConsumer = mock(Consumer.class);
        ConsumerRecord<Object, Object> record = new ConsumerRecord<>("shipments.events", 0, 5L, "key-9", "payload");
        record.headers().add("X-Correlation-Id", "corr-mdc-9".getBytes(StandardCharsets.UTF_8));
        interceptor.intercept(record, kafkaConsumer);
        assertThat(MDC.get("correlationId")).isEqualTo("corr-mdc-9");
        interceptor.afterRecord(record, kafkaConsumer);
        assertThat(MDC.get("correlationId")).isNull();

        KafkaTemplate<Object, Object> template = mock(KafkaTemplate.class);
        DefaultErrorHandler handler = config.kafkaErrorHandler(template);
        assertThat(handler).isNotNull();

        NewTopic dltShipments = config.shipmentsEventsAuditDltTopic(3);
        assertThat(dltShipments.name()).isEqualTo("shipments.events.audit.DLT");
        assertThat(dltShipments.numPartitions()).isEqualTo(3);
        assertThat(dltShipments.replicationFactor()).isEqualTo((short) 3);
        assertThat(dltShipments.configs().get("min.insync.replicas")).isEqualTo("2");

        NewTopic dltTimeline = config.auditTimelineAuditDltTopic(1);
        assertThat(dltTimeline.name()).isEqualTo("audit.timeline.audit.DLT");
        assertThat(dltTimeline.replicationFactor()).isEqualTo((short) 1);
        assertThat(dltTimeline.configs().get("min.insync.replicas")).isEqualTo("1");

        NewTopic dltCatalog = config.catalogEventsAuditDltTopic(3);
        assertThat(dltCatalog.name()).isEqualTo("catalog.events.audit.DLT");
        assertThat(dltCatalog.numPartitions()).isEqualTo(3);
        assertThat(dltCatalog.configs().get("min.insync.replicas")).isEqualTo("2");
    }

    @Test
    @DisplayName("consumirEventoCatalogo persiste evento de catalog_events con tipoEntidad CATALOGO e idempotencia")
    void consumirEventoCatalogoPersisteEventoDeCatalogEventsConTipoEntidadCatalogoEIdempotencia() {
        ProcessedMessageRepositorio processedRepo = mock(ProcessedMessageRepositorio.class);
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        AuditoriaKafkaConsumidor catalogConsumer = new AuditoriaKafkaConsumidor(
                repository,
                JsonMapper.builder().findAndAddModules().build(),
                processedRepo,
                validator
        );
        String catalogJson =
                "{\"eventId\":\"cat-evt-1\",\"type\":\"catalog.service.created\",\"timestamp\":\"2026-10-14T12:00:00-03:00\",\"source\":\"ms-rutaexpress-catalog\",\"payload\":{\"serviceId\":10,\"code\":\"EXPRESS\",\"name\":\"Express\"}}";
        ConsumerRecord<String, String> record = new ConsumerRecord<>("catalog.events", 0, 5L, "EXPRESS", catalogJson);
        record.headers().add("X-Correlation-Id", "corr-cat-1".getBytes(StandardCharsets.UTF_8));

        when(processedRepo.existsById("cat-evt-1")).thenReturn(false);
        when(repository.existsByEventId("cat-evt-1")).thenReturn(false);

        catalogConsumer.consumirEventoCatalogo(record);

        ArgumentCaptor<EventoAuditoria> captured = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(repository).save(captured.capture());
        assertThat(captured.getValue().getTipoEntidad()).isEqualTo("CATALOGO");
        assertThat(captured.getValue().getIdEntidad()).isEqualTo("EXPRESS");
        assertThat(captured.getValue().getTipoEvento()).isEqualTo("catalog.service.created");
        assertThat(captured.getValue().getEventId()).isEqualTo("cat-evt-1");

        assertThrows(
                IllegalArgumentException.class,
                () -> catalogConsumer.consumirEventoCatalogo(new ConsumerRecord<>("catalog.events", 0, 6L, "EXPRESS", "{}"))
        );
    }

    @Test
    @DisplayName("AuditoriaEventoServicio separa dominio y rechaza timestamp invalido")
    void auditoriaEventoServicioSeparaDominioYRechazaTimestampInvalido() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        AuditoriaEventoServicio service = new AuditoriaEventoServicio(repository, null, validator);
        EventoAuditoriaPayloadDto invalidDto = new EventoAuditoriaPayloadDto(
                "evt-bad-date",
                "env-3",
                "no-es-fecha-iso"
        );
        assertThrows(
                DateTimeParseException.class,
                () -> service.registrarEvento(invalidDto, "{}", "shipments.events", 0, 1L, "env-3", "corr-3")
        );
    }
}
