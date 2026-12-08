package com.rutaexpress.catalog.event;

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
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Component
public class CatalogEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(CatalogEventPublisher.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final String catalogTopic;
    private final boolean kafkaEnabled;

    private final ThreadPoolExecutor ejecutor = new ThreadPoolExecutor(
        1, 2, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(1000),
        tarea -> {
            Thread thread = new Thread(tarea, "kafka-catalog-eventos");
            thread.setDaemon(true);
            return thread;
        },
        (r, e) -> logger.warn("Cola de eventos Kafka de catálogo llena; se omite publicación para no bloquear el servicio")
    );

    public CatalogEventPublisher(
        @Autowired(required = false) KafkaTemplate<String, Object> kafkaTemplate,
        @Value("${app.kafka.topics.catalog-events:catalog.events}") String catalogTopic,
        @Value("${app.kafka.enabled:true}") boolean kafkaEnabled
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.catalogTopic = catalogTopic;
        this.kafkaEnabled = kafkaEnabled;
    }

    public void publishServiceCreated(
        long serviceId,
        String code,
        String name,
        String category,
        double basePrice,
        int estimatedHours
    ) {
        ServiceCreatedPayload payload = new ServiceCreatedPayload(serviceId, code, name, category, basePrice, estimatedHours);
        EventEnvelope<ServiceCreatedPayload> envelope = new EventEnvelope<>("catalog.service.created", payload);
        sendEvent(code, envelope);
    }

    public void publishServiceUpdated(long serviceId, String code, String status, boolean active) {
        ServiceUpdatedPayload payload = new ServiceUpdatedPayload(serviceId, code, status, active);
        EventEnvelope<ServiceUpdatedPayload> envelope = new EventEnvelope<>("catalog.service.updated", payload);
        sendEvent(code, envelope);
    }

    public void publishCapacityUpdated(
        long serviceId,
        long capacityId,
        String zone,
        String vehicleType,
        int maxDailyPackages,
        int currentBookedPackages,
        int availablePackages
    ) {
        CapacityUpdatedPayload payload = new CapacityUpdatedPayload(
            serviceId,
            capacityId,
            zone,
            vehicleType,
            maxDailyPackages,
            currentBookedPackages,
            availablePackages
        );
        EventEnvelope<CapacityUpdatedPayload> envelope = new EventEnvelope<>("catalog.capacity.updated", payload);
        sendEvent("capacity-" + capacityId, envelope);
    }

    public void publishTariffUpdated(
        long serviceId,
        long tariffId,
        String originZone,
        String destinationZone,
        double baseFare,
        double perKmRate,
        double perKgRate,
        double minFare
    ) {
        TariffUpdatedPayload payload = new TariffUpdatedPayload(
            serviceId,
            tariffId,
            originZone,
            destinationZone,
            baseFare,
            perKmRate,
            perKgRate,
            minFare
        );
        EventEnvelope<TariffUpdatedPayload> envelope = new EventEnvelope<>("catalog.tariff.updated", payload);
        sendEvent("tariff-" + tariffId, envelope);
    }

    private void sendEvent(String key, EventEnvelope<?> envelope) {
        if (!kafkaEnabled || kafkaTemplate == null) {
            logger.debug("Kafka publishing disabled or template not present. Skipping event {}", envelope.type());
            return;
        }
        despuesDelCommit(() -> publicarRegistro(key, envelope));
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
            accion.run();
        }
    }

    private void publicarRegistro(String key, EventEnvelope<?> envelope) {
        if (kafkaTemplate == null) {
            return;
        }
        String correlationId = envelope.correlationId() != null ? envelope.correlationId() : key;
        String prevCorrelation = MDC.get("correlationId");
        MDC.put("correlationId", correlationId);
        try {
            ProducerRecord<String, Object> record = new ProducerRecord<>(catalogTopic, key, envelope);
            record.headers().add("X-Correlation-Id", correlationId.getBytes(StandardCharsets.UTF_8));
            record.headers().add("X-Trace-Id", envelope.traceId().getBytes(StandardCharsets.UTF_8));
            record.headers().add("X-Event-Id", envelope.eventId().getBytes(StandardCharsets.UTF_8));
            kafkaTemplate.send(record).whenComplete((result, ex) -> {
                MDC.put("correlationId", correlationId);
                try {
                    if (ex != null) {
                        logger.warn(
                            "Could not publish Kafka event {} [correlationId={}]: {}",
                            envelope.type(), correlationId, ex.getMessage()
                        );
                    } else {
                        Integer partition = (result != null && result.getRecordMetadata() != null)
                            ? result.getRecordMetadata().partition()
                            : null;
                        logger.info(
                            "Published Kafka event {} with key {} to partition {} [correlationId={}]",
                            envelope.type(), key, partition, correlationId
                        );
                    }
                } finally {
                    MDC.remove("correlationId");
                }
            });
        } catch (Exception ex) {
            logger.warn(
                "Error attempting to send Kafka event {} [correlationId={}]: {}",
                envelope.type(), correlationId, ex.getMessage()
            );
        } finally {
            if (prevCorrelation != null) {
                MDC.put("correlationId", prevCorrelation);
            } else {
                MDC.remove("correlationId");
            }
        }
    }
}
