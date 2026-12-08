package com.rutaexpress.kafkaadmin;

import org.apache.kafka.clients.producer.ProducerInterceptor;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.slf4j.MDC;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * Interceptor del Productor que garantiza un Correlation ID (Trace ID) en los Headers de Kafka
 * para trazabilidad distribuida junto con SLF4J MDC.
 */
public class CorrelationIdProducerInterceptor implements ProducerInterceptor<String, String> {

    @Override
    public ProducerRecord<String, String> onSend(ProducerRecord<String, String> record) {
        if (record.headers().lastHeader("X-Correlation-Id") == null) {
            String mdcId = MDC.get("correlationId");
            String correlationId = mdcId != null ? mdcId : UUID.randomUUID().toString();
            record.headers().add("X-Correlation-Id", correlationId.getBytes(StandardCharsets.UTF_8));
        }
        return record;
    }

    @Override
    public void onAcknowledgement(RecordMetadata metadata, Exception exception) {
    }

    @Override
    public void close() {
    }

    @Override
    public void configure(Map<String, ?> configs) {
    }
}
