package com.rutaexpress.shipments.eventos;

import com.rutaexpress.shipments.dominio.Envio;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Publica los cambios de estado en Kafka (auditoría y reportes de la EP1).
 *  - Se envía después del commit: si la transacción se revierte no quedan eventos de cambios que nunca ocurrieron.
 *  - Se envía en un hilo aparte: un Kafka caído nunca retrasa la respuesta HTTP (P1-13).
 *  - Con app.kafka.enabled=false no se hace nada.
 */
@Component
public class EnvioEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(EnvioEventPublisher.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final String topicShipmentsEvents;
    private final String topicEnviosEvents;
    private final boolean kafkaEnabled;

    private final ThreadPoolExecutor ejecutor = new ThreadPoolExecutor(
            1, 2, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(1000),
            tarea -> {
                Thread thread = new Thread(tarea, "kafka-eventos");
                thread.setDaemon(true);
                return thread;
            },
            (r, executor) -> logger.warn("Cola de publicación Kafka de envíos llena; se descarta evento para no afectar transacción")
    );

    public EnvioEventPublisher(
            @Autowired(required = false) KafkaTemplate<String, Object> kafkaTemplate,
            @Value("${app.kafka.topics.shipments-events:shipments.events}") String topicShipmentsEvents,
            @Value("${app.kafka.topics.envios-events:audit.timeline}") String topicEnviosEvents,
            @Value("${app.kafka.enabled:true}") boolean kafkaEnabled
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.topicShipmentsEvents = topicShipmentsEvents;
        this.topicEnviosEvents = topicEnviosEvents;
        this.kafkaEnabled = kafkaEnabled;
    }

    public void publicarCambioEstado(Envio envio) {
        publicarCambioEstado(envio, "SISTEMA");
    }

    public void publicarCambioEstado(Envio envio, String actor) {
        if (!kafkaEnabled || kafkaTemplate == null) {
            logger.debug("Kafka deshabilitado; se omite el evento {} del envío {}", envio.getStatus(), envio.getId());
            return;
        }
        EventoEnvioKafka evento = new EventoEnvioKafka(
                UUID.randomUUID().toString(),
                envio.getId(),
                envio.getServiceType() != null ? envio.getServiceType() : envio.getServiceCode(),
                envio.getStatus().name(),
                OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                envio.getTrackingCode(),
                envio.getZone() != null ? envio.getZone() : "CENTRO",
                envio.getWeightKg().doubleValue(),
                envio.getPackagesCount(),
                envio.getPrice() != null ? envio.getPrice().doubleValue() : 0.0,
                actor
        );

        despuesDelCommit(() -> {
            enviar(topicShipmentsEvents, envio.getId(), evento);
            enviar(topicEnviosEvents, evento.eventId(), evento);
        });
    }

    private void despuesDelCommit(Runnable accion) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    ejecutor.execute(accion);
                }
            });
        } else {
            ejecutor.execute(accion);
        }
    }

    private void enviar(String topic, String key, EventoEnvioKafka evento) {
        String prevCorrelation = MDC.get("correlationId");
        MDC.put("correlationId", evento.correlationId());
        try {
            ProducerRecord<String, Object> record = new ProducerRecord<>(topic, key, evento);
            record.headers().add("X-Correlation-Id", evento.correlationId().getBytes(StandardCharsets.UTF_8));
            record.headers().add("X-Trace-Id", evento.traceId().getBytes(StandardCharsets.UTF_8));
            record.headers().add("X-Event-Id", evento.eventId().getBytes(StandardCharsets.UTF_8));
            var future = kafkaTemplate.send(record);
            if (future != null) {
                future.whenComplete((result, ex) -> {
                    MDC.put("correlationId", evento.correlationId());
                    try {
                        if (ex != null) {
                            logger.warn("No se pudo publicar en {} [correlationId={}]: {}", topic, evento.correlationId(), ex.getMessage());
                        } else {
                            logger.info("Evento de envío {} publicado en {} (key={}, correlationId={})", evento.status(), topic, key, evento.correlationId());
                        }
                    } finally {
                        MDC.remove("correlationId");
                    }
                });
            }
        } catch (Exception ex) {
            logger.warn("Error publicando evento en {} [correlationId={}]: {}", topic, evento.correlationId(), ex.getMessage());
        } finally {
            if (prevCorrelation != null) {
                MDC.put("correlationId", prevCorrelation);
            } else {
                MDC.remove("correlationId");
            }
        }
    }
}
