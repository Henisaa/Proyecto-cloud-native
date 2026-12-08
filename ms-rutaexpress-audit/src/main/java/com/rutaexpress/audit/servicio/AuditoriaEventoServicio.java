package com.rutaexpress.audit.servicio;

import com.rutaexpress.audit.consumidor.EventoAuditoriaPayloadDto;
import com.rutaexpress.audit.dominio.EventoAuditoria;
import com.rutaexpress.audit.dominio.ProcessedMessage;
import com.rutaexpress.audit.repositorio.AuditoriaRepositorio;
import com.rutaexpress.audit.repositorio.ProcessedMessageRepositorio;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lógica de dominio de auditoría desacoplada del transporte Kafka.
 * Valida payloads, aplica idempotencia Check-then-Act sobre PROCESSED_MESSAGES
 * y persiste la traza histórica en AUDITORIA_EVENTOS.
 */
@Service
public class AuditoriaEventoServicio {

    private static final Logger logger = LoggerFactory.getLogger(AuditoriaEventoServicio.class);

    private final AuditoriaRepositorio auditoriaRepositorio;
    private final ProcessedMessageRepositorio processedMessageRepositorio;
    private final Validator validator;

    @Autowired
    public AuditoriaEventoServicio(
            AuditoriaRepositorio auditoriaRepositorio,
            @Autowired(required = false) ProcessedMessageRepositorio processedMessageRepositorio,
            @Autowired(required = false) Validator validator
    ) {
        this.auditoriaRepositorio = auditoriaRepositorio;
        this.processedMessageRepositorio = processedMessageRepositorio;
        this.validator = validator;
    }

    @Transactional
    public boolean registrarEvento(
            EventoAuditoriaPayloadDto dto,
            String rawPayload,
            String topic,
            int partition,
            long offset,
            String key,
            String correlationId
    ) {
        if (validator != null) {
            Set<ConstraintViolation<EventoAuditoriaPayloadDto>> violations = validator.validate(dto);
            if (!violations.isEmpty()) {
                throw new ConstraintViolationException(violations);
            }
        }

        logger.info(
                "Evento {} recibido ID: {} (tópico={}, partición={}, offset={}, key={}, correlationId={})",
                dto.type(), dto.eventId(), topic, partition, offset, key != null ? key : "(sin key)", correlationId
        );

        if ((processedMessageRepositorio != null && processedMessageRepositorio.existsById(dto.eventId()))
                || auditoriaRepositorio.existsByEventId(dto.eventId())) {
            logger.info("Evento duplicado detectado en processed_messages ID: {}, ignorando", dto.eventId());
            return false;
        }

        if (processedMessageRepositorio != null) {
            try {
                processedMessageRepositorio.save(new ProcessedMessage(dto.eventId(), topic));
            } catch (DataIntegrityViolationException ex) {
                logger.info("Unique Constraint Violation en processed_messages para ID: {}, ignorando duplicado", dto.eventId());
                return false;
            }
        }

        Instant timestamp;
        try {
            timestamp = Instant.parse(dto.timestamp());
        } catch (DateTimeParseException ex) {
            timestamp = OffsetDateTime.parse(dto.timestamp()).toInstant();
        }

        auditoriaRepositorio.save(
                new EventoAuditoria(
                        null,
                        dto.shipmentId(),
                        dto.entityType(),
                        dto.type(),
                        dto.source(),
                        rawPayload,
                        dto.actor(),
                        timestamp,
                        dto.eventId()
                )
        );
        return true;
    }
}
