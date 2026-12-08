package com.rutaexpress.report.configuracion;

import jakarta.validation.ConstraintViolationException;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.annotation.KafkaListenerConfigurer;
import org.springframework.kafka.config.KafkaListenerEndpointRegistrar;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.messaging.handler.annotation.support.MethodArgumentNotValidException;
import org.springframework.util.backoff.ExponentialBackOff;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import tools.jackson.core.JacksonException;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeParseException;

@Configuration
@EnableKafka
public class KafkaErrorConfig implements KafkaListenerConfigurer {

    private static final Logger logger = LoggerFactory.getLogger(KafkaErrorConfig.class);

    private final LocalValidatorFactoryBean validator;
    private final int dltPartitions;
    private final String dltRetentionMs;
    private final String dltCleanupPolicy;

    @Autowired
    public KafkaErrorConfig(
            @Autowired(required = false) LocalValidatorFactoryBean validator,
            @Value("${app.kafka.topics.dlt-partitions:3}") int dltPartitions,
            @Value("${app.kafka.topics.dlt-retention-ms:1209600000}") String dltRetentionMs,
            @Value("${app.kafka.topics.dlt-cleanup-policy:delete}") String dltCleanupPolicy
    ) {
        this.validator = validator;
        this.dltPartitions = dltPartitions;
        this.dltRetentionMs = dltRetentionMs;
        this.dltCleanupPolicy = dltCleanupPolicy;
    }

    public KafkaErrorConfig(LocalValidatorFactoryBean validator) {
        this(validator, 3, "1209600000", "delete");
    }

    @Override
    public void configureKafkaListeners(KafkaListenerEndpointRegistrar registrar) {
        if (validator != null) {
            registrar.setValidator(validator);
        }
    }

    @Bean
    public RecordInterceptor<Object, Object> kafkaMdcRecordInterceptor() {
        return new RecordInterceptor<>() {
            @Override
            public ConsumerRecord<Object, Object> intercept(
                    ConsumerRecord<Object, Object> record,
                    Consumer<Object, Object> consumer
            ) {
                Header header = record.headers().lastHeader("X-Correlation-Id");
                if (header == null) {
                    header = record.headers().lastHeader("X-Trace-Id");
                }
                String correlationId;
                if (header != null && header.value() != null) {
                    correlationId = new String(header.value(), StandardCharsets.UTF_8);
                } else if (record.key() != null) {
                    correlationId = record.key().toString();
                } else {
                    correlationId = record.topic() + "-" + record.partition() + "-" + record.offset();
                }
                MDC.put("correlationId", correlationId);
                return record;
            }

            @Override
            public void afterRecord(
                    ConsumerRecord<Object, Object> record,
                    Consumer<Object, Object> consumer
            ) {
                MDC.remove("correlationId");
            }
        };
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<Object, Object> template) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template, (record, ex) -> {
            String correlationId = MDC.get("correlationId");
            if (correlationId == null) {
                correlationId = record.key() != null ? record.key().toString() : "N/A";
            }
            logger.error(
                    "Fallo definitivo ID: {}, enviando a DLT ({}.report.DLT): {}",
                    correlationId, record.topic(), ex.getMessage()
            );
            return new TopicPartition(record.topic() + ".report.DLT", record.partition());
        });
        recoverer.setFailIfSendResultIsError(true);

        ExponentialBackOff backOff = new ExponentialBackOff(1000L, 2.0);
        backOff.setMaxInterval(8000L);
        backOff.setMaxElapsedTime(7000L);

        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);
        errorHandler.addNotRetryableExceptions(
                DeserializationException.class,
                JacksonException.class,
                DateTimeParseException.class,
                MethodArgumentNotValidException.class,
                ConstraintViolationException.class,
                IllegalArgumentException.class
        );
        errorHandler.setRetryListeners((record, ex, deliveryAttempt) -> {
            String correlationId = MDC.get("correlationId");
            if (correlationId == null) {
                correlationId = record.key() != null ? record.key().toString() : "N/A";
            }
            logger.warn(
                    "Fallo al procesar ID: {}, reintentando (intento {})... causa: {}",
                    correlationId, deliveryAttempt, ex != null ? ex.getMessage() : null
            );
        });
        return errorHandler;
    }

    @Bean
    @ConditionalOnProperty(name = "app.kafka.topics.auto-create", havingValue = "true", matchIfMissing = true)
    public NewTopic shipmentsEventsReportDltTopic(
            @Value("${app.kafka.replication-factor:3}") int replicas
    ) {
        int factor = Math.max(1, Math.min(3, replicas));
        return TopicBuilder.name("shipments.events.report.DLT")
                .partitions(Math.max(1, dltPartitions))
                .replicas(factor)
                .config("retention.ms", dltRetentionMs)
                .config("cleanup.policy", dltCleanupPolicy)
                .config("min.insync.replicas", factor >= 3 ? "2" : "1")
                .build();
    }
}
