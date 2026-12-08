package com.rutaexpress.audit.consumidor;

import com.rutaexpress.audit.repositorio.AuditoriaRepositorio;
import com.rutaexpress.audit.repositorio.ProcessedMessageRepositorio;
import com.rutaexpress.audit.servicio.AuditoriaEventoServicio;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class AuditoriaKafkaConsumidor {

    private final AuditoriaEventoServicio auditoriaEventoServicio;
    private final ObjectMapper mapper;

    @Autowired
    public AuditoriaKafkaConsumidor(AuditoriaEventoServicio auditoriaEventoServicio, ObjectMapper mapper) {
        this.auditoriaEventoServicio = auditoriaEventoServicio;
        this.mapper = mapper;
    }

    public AuditoriaKafkaConsumidor(AuditoriaRepositorio auditoriaRepositorio, ObjectMapper mapper) {
        this(auditoriaRepositorio, mapper, null, null);
    }

    public AuditoriaKafkaConsumidor(
            AuditoriaRepositorio auditoriaRepositorio,
            ObjectMapper mapper,
            ProcessedMessageRepositorio processedMessageRepositorio,
            Validator validator
    ) {
        this(new AuditoriaEventoServicio(auditoriaRepositorio, processedMessageRepositorio, validator), mapper);
    }

    @KafkaListener(
            topics = {"shipments.events", "audit.timeline"},
            groupId = "${spring.kafka.consumer.group-id:ms-rutaexpress-audit-group}",
            concurrency = "${app.kafka.listener.concurrency:3}"
    )
    public void consumirEvento(ConsumerRecord<String, String> registro) {
        String headerCorrelation = extractHeaderCorrelation(registro);

        JsonNode data = mapper.readTree(registro.value());
        String eventId = data.path("eventId").asText("");
        if (eventId.isBlank()) {
            throw new IllegalArgumentException("Evento sin eventId");
        }

        String defaultKey = registro.key() != null ? registro.key() : "";
        String entity = data.path("shipmentId").asText(defaultKey);
        if (entity.isBlank()) {
            throw new IllegalArgumentException("Evento sin shipmentId");
        }

        String timestampRaw = data.path("timestamp").asText("");
        String dtoCorrelation = headerCorrelation != null
                ? headerCorrelation
                : data.path("correlationId").asText(entity);
        EventoAuditoriaPayloadDto dto = new EventoAuditoriaPayloadDto(
                eventId,
                entity,
                timestampRaw,
                data.path("type").asText("shipment.status.changed"),
                data.path("source").asText("ms-rutaexpress-shipments"),
                data.path("actor").asText("SISTEMA"),
                dtoCorrelation
        );

        String correlationId = dto.correlationId() != null ? dto.correlationId() : entity;
        String previousMdc = MDC.get("correlationId");
        MDC.put("correlationId", correlationId);
        try {
            auditoriaEventoServicio.registrarEvento(
                    dto,
                    registro.value(),
                    registro.topic(),
                    registro.partition(),
                    registro.offset(),
                    registro.key(),
                    correlationId
            );
        } finally {
            if (previousMdc != null) {
                MDC.put("correlationId", previousMdc);
            } else {
                MDC.remove("correlationId");
            }
        }
    }

    @KafkaListener(
            topics = {"catalog.events"},
            groupId = "${spring.kafka.consumer.group-id:ms-rutaexpress-audit-group}",
            concurrency = "${app.kafka.listener.concurrency:3}"
    )
    public void consumirEventoCatalogo(ConsumerRecord<String, String> registro) {
        String headerCorrelation = extractHeaderCorrelation(registro);

        JsonNode data = mapper.readTree(registro.value());
        String eventId = data.path("eventId").asText("");
        if (eventId.isBlank()) {
            throw new IllegalArgumentException("Evento de catálogo sin eventId");
        }

        JsonNode payloadNode = data.path("payload");
        String code = payloadNode.path("code").asText("");
        String entity;
        if (!code.isBlank()) {
            entity = code;
        } else {
            String serviceId = payloadNode.path("serviceId").asText("");
            if (!serviceId.isBlank()) {
                entity = serviceId;
            } else {
                entity = registro.key() != null ? registro.key() : "";
            }
        }
        if (entity.isBlank()) {
            throw new IllegalArgumentException("Evento de catálogo sin identificador de entidad");
        }

        String timestampRaw = data.path("timestamp").asText("");
        String rawCorrelation = data.path("correlationId").asText("");
        String dtoCorrelation = headerCorrelation != null
                ? headerCorrelation
                : (!rawCorrelation.isBlank() ? rawCorrelation : entity);
        EventoAuditoriaPayloadDto dto = new EventoAuditoriaPayloadDto(
                eventId,
                entity,
                timestampRaw,
                data.path("type").asText("catalog.event"),
                data.path("source").asText("ms-rutaexpress-catalog"),
                data.path("actor").asText("SISTEMA"),
                dtoCorrelation,
                "CATALOGO"
        );

        String correlationId = dto.correlationId() != null ? dto.correlationId() : entity;
        String previousMdc = MDC.get("correlationId");
        MDC.put("correlationId", correlationId);
        try {
            auditoriaEventoServicio.registrarEvento(
                    dto,
                    registro.value(),
                    registro.topic(),
                    registro.partition(),
                    registro.offset(),
                    registro.key(),
                    correlationId
            );
        } finally {
            if (previousMdc != null) {
                MDC.put("correlationId", previousMdc);
            } else {
                MDC.remove("correlationId");
            }
        }
    }

    private String extractHeaderCorrelation(ConsumerRecord<String, String> registro) {
        Header header = registro.headers().lastHeader("X-Correlation-Id");
        if (header == null || header.value() == null) {
            return null;
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }
}
