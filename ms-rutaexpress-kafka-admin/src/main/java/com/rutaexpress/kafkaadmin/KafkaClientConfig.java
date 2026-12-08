package com.rutaexpress.kafkaadmin;

import jakarta.validation.ConstraintViolationException;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.annotation.KafkaListenerConfigurer;
import org.springframework.kafka.config.KafkaListenerEndpointRegistrar;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Configuration
@EnableKafka
public class KafkaClientConfig implements KafkaListenerConfigurer {

    private final Logger logger = LoggerFactory.getLogger(getClass());
    private final LocalValidatorFactoryBean validator;

    public KafkaClientConfig(@Autowired(required = false) LocalValidatorFactoryBean validator) {
        this.validator = validator;
    }

    @Override
    public void configureKafkaListeners(KafkaListenerEndpointRegistrar registrar) {
        if (validator != null) {
            registrar.setValidator(validator);
        }
    }

    @Bean(destroyMethod = "close")
    public AdminClient adminClient(@Value("${spring.kafka.bootstrap-servers}") String bootstrap) {
        Map<String, Object> props = new HashMap<>();
        props.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
        props.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, 10000);
        props.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, 15000);
        return AdminClient.create(props);
    }

    @Bean
    public ProducerFactory<String, String> producerFactory(@Value("${spring.kafka.bootstrap-servers}") String bootstrap) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.PARTITIONER_CLASS_CONFIG, TutorialPartitioner.class);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        // --- TUNING DE ALTO RENDIMIENTO ---
        // 1. Batch Size: Aumentar a 32KB (Default 16KB)
        props.put(ProducerConfig.BATCH_SIZE_CONFIG, 32 * 1024);
        // 2. Linger MS: Esperar 20ms antes de enviar
        props.put(ProducerConfig.LINGER_MS_CONFIG, 20);
        // 3. Compression: Snappy (Balance entre CPU y Red)
        props.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "snappy");
        // 4. Buffer Memory: 64MB (Default 32MB) para acumular ráfagas masivas
        props.put(ProducerConfig.BUFFER_MEMORY_CONFIG, 64 * 1024 * 1024);
        // 5. Observabilidad: Propagar X-Correlation-Id en Headers
        props.put(ProducerConfig.INTERCEPTOR_CLASSES_CONFIG, List.of(CorrelationIdProducerInterceptor.class.getName()));
        return new DefaultKafkaProducerFactory<>(props);
    }

    @Bean
    public KafkaTemplate<String, String> kafkaTemplate(ProducerFactory<String, String> producerFactory) {
        return new KafkaTemplate<>(producerFactory);
    }

    @Bean
    public RecordInterceptor<Object, Object> kafkaMdcRecordInterceptor() {
        return new RecordInterceptor<>() {
            @Override
            public ConsumerRecord<Object, Object> intercept(ConsumerRecord<Object, Object> record, Consumer<Object, Object> consumer) {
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
            public void afterRecord(ConsumerRecord<Object, Object> record, Consumer<Object, Object> consumer) {
                MDC.remove("correlationId");
            }
        };
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template, (record, ex) -> {
            String mdcId = MDC.get("correlationId");
            String correlationId = mdcId != null ? mdcId : (record.key() != null ? record.key().toString() : "N/A");
            logger.error("Fallo definitivo ID: {}, enviando a DLT ({}.DLT): {}", correlationId, record.topic(), ex.getMessage());
            return new TopicPartition(record.topic() + ".DLT", record.partition());
        });
        recoverer.setFailIfSendResultIsError(true);

        ExponentialBackOff backOff = new ExponentialBackOff(1000L, 2.0);
        backOff.setMaxInterval(8000L);
        backOff.setMaxElapsedTime(7000L);

        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(
            DeserializationException.class,
            JacksonException.class,
            DateTimeParseException.class,
            MethodArgumentNotValidException.class,
            ConstraintViolationException.class,
            IllegalArgumentException.class
        );
        handler.setRetryListeners((record, ex, deliveryAttempt) -> {
            String mdcId = MDC.get("correlationId");
            String correlationId = mdcId != null ? mdcId : (record.key() != null ? record.key().toString() : "N/A");
            logger.warn(
                "Fallo al procesar ID: {}, reintentando (intento {})... causa: {}",
                correlationId,
                deliveryAttempt,
                ex != null ? ex.getMessage() : null
            );
        });
        return handler;
    }
}
