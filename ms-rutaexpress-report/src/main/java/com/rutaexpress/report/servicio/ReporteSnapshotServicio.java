package com.rutaexpress.report.servicio;

import com.rutaexpress.report.dominio.EnvioEventoKafka;
import com.rutaexpress.report.dominio.SnapshotEnvio;
import com.rutaexpress.report.repositorio.ReporteEnvioRepositorio;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Set;

/**
 * Lógica de dominio para construir y actualizar los snapshots de KPIs de envíos
 * manteniendo idempotencia por eventId y temporal ante eventos repetidos o desordenados.
 */
@Service
public class ReporteSnapshotServicio {

    private static final Logger logger = LoggerFactory.getLogger(ReporteSnapshotServicio.class);

    private final ReporteEnvioRepositorio repositorio;
    private final Validator validator;

    @Autowired
    public ReporteSnapshotServicio(
            ReporteEnvioRepositorio repositorio,
            @Autowired(required = false) Validator validator
    ) {
        this.repositorio = repositorio;
        this.validator = validator;
    }

    public ReporteSnapshotServicio(ReporteEnvioRepositorio repositorio) {
        this(repositorio, null);
    }

    @Transactional
    @CacheEvict(value = {"kpis", "top-services"}, allEntries = true)
    public boolean procesarSnapshot(EnvioEventoKafka evento, String correlationId) {
        if (validator != null) {
            Set<ConstraintViolation<EnvioEventoKafka>> violations = validator.validate(evento);
            if (!violations.isEmpty()) {
                throw new ConstraintViolationException(violations);
            }
        }

        OffsetDateTime ahora = evento.timestamp() != null ? evento.timestamp() : OffsetDateTime.now();
        SnapshotEnvio snapshot = repositorio.findById(evento.shipmentId()).orElseGet(() ->
                new SnapshotEnvio(
                        evento.shipmentId(),
                        evento.serviceType() != null ? evento.serviceType() : "ESTANDAR",
                        evento.status(),
                        ahora,
                        null,
                        null,
                        ahora,
                        null
                )
        );

        boolean hasEventId = evento.eventId() != null && !evento.eventId().isBlank();
        if (hasEventId && Objects.equals(evento.eventId(), snapshot.getLastEventId())) {
            logger.info(
                    "Evento duplicado por eventId para ID: {}, ignorando (idempotencia, correlationId={})",
                    evento.eventId(), correlationId
            );
            return false;
        }

        if (ahora.isBefore(snapshot.getUpdatedAt())) {
            logger.info(
                    "Evento duplicado o desordenado para ID: {}, ignorando (idempotencia, correlationId={})",
                    evento.eventId() != null ? evento.eventId() : evento.shipmentId(), correlationId
            );
            return false;
        }

        snapshot.setCurrentStatus(evento.status());
        if (evento.serviceType() != null) {
            snapshot.setServiceType(evento.serviceType());
        }
        snapshot.setUpdatedAt(ahora);
        if (hasEventId) {
            snapshot.setLastEventId(evento.eventId());
        }

        if ("ENTREGADO".equalsIgnoreCase(evento.status()) && snapshot.getDeliveredAt() == null) {
            snapshot.setDeliveredAt(ahora);
            long minutos = Math.max(0L, Duration.between(snapshot.getCreatedAt(), ahora).toMinutes());
            snapshot.setLeadTimeMinutes(BigDecimal.valueOf(minutos));
        }

        repositorio.save(snapshot);
        logger.info("Snapshot actualizado para envio {}: estado {}", evento.shipmentId(), evento.status());
        return true;
    }
}
