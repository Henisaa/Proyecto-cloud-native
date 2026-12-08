package com.rutaexpress.kafkaadmin;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * Servicio que implementa los 5 pilares de la guía "Manejo de Errores en Arquitecturas de Streaming":
 * 1. Validación de Payloads (JSR-380 @Valid + ErrorHandlingDeserializer).
 * 2. Control de Reintentos (DefaultErrorHandler + ExponentialBackOff 1s, 2s, 4s).
 * 3. Dead Letter Topics (.DLT) con Header Enrichment y Herramienta de Reprocesamiento.
 * 4. Idempotencia del Consumidor (patrón Check-then-Act sobre tabla/registro processed_messages).
 * 5. Observabilidad y Logging Contextual (Correlation ID en Headers Kafka + SLF4J MDC).
 */
@Service
public class KafkaErrorHandlingService {

    public static final String TOPIC_PRINCIPAL = "ordenes-creadas";
    public static final String TOPIC_DLT = "ordenes-creadas.DLT";
    public static final String CONSUMER_GROUP = "error-handling-group";

    private final Logger logger = LoggerFactory.getLogger(getClass());
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final Validator validator;
    private final ObjectMapper mapper;

    // Tabla de control equivalente a processed_messages (message_id PK, timestamp)
    private final ConcurrentHashMap<String, ProcessedMessageRegistro> processedMessages = new ConcurrentHashMap<>();
    private final ConcurrentLinkedDeque<DeadLetterMensajeDto> dltStore = new ConcurrentLinkedDeque<>();
    private final ConcurrentLinkedDeque<LogContextualDto> logHistory = new ConcurrentLinkedDeque<>();
    private final ConcurrentHashMap<String, AtomicInteger> transientRetryAttempts = new ConcurrentHashMap<>();

    private final AtomicLong totalReceived = new AtomicLong(0);
    private final AtomicLong totalProcessed = new AtomicLong(0);
    private final AtomicLong totalDuplicatesIgnored = new AtomicLong(0);
    private final AtomicLong totalRetries = new AtomicLong(0);
    private final AtomicLong totalSentToDlt = new AtomicLong(0);
    private final AtomicLong totalReprocessed = new AtomicLong(0);

    @Autowired
    public KafkaErrorHandlingService(
        @Autowired(required = false) KafkaTemplate<String, String> kafkaTemplate,
        @Autowired(required = false) Validator validator,
        @Autowired(required = false) ObjectMapper objectMapper
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.validator = validator;
        this.mapper = objectMapper != null ? objectMapper : JsonMapper.builder().findAndAddModules().build();
    }

    public KafkaErrorHandlingService(KafkaTemplate<String, String> kafkaTemplate) {
        this(kafkaTemplate, null, null);
    }

    public KafkaErrorHandlingService(KafkaTemplate<String, String> kafkaTemplate, Validator validator) {
        this(kafkaTemplate, validator, null);
    }

    @KafkaListener(topics = TOPIC_PRINCIPAL, groupId = CONSUMER_GROUP)
    public void consumirOrden(ConsumerRecord<String, String> record) {
        if (record.headers().lastHeader("X-Locally-Simulated") != null) {
            return;
        }
        var corrHeader = record.headers().lastHeader("X-Correlation-Id");
        String headerCorr = (corrHeader != null && corrHeader.value() != null)
            ? new String(corrHeader.value(), StandardCharsets.UTF_8)
            : null;
        procesarMensaje(record.topic(), record.key(), record.value(), headerCorr, false);
    }

    @KafkaListener(topics = TOPIC_DLT, groupId = "dlt-audit-group")
    public void consumirDlt(
        ConsumerRecord<String, String> record,
        @Header(name = KafkaHeaders.DLT_EXCEPTION_FQCN, required = false) byte[] exFqcn,
        @Header(name = KafkaHeaders.DLT_EXCEPTION_MESSAGE, required = false) byte[] exMsg,
        @Header(name = KafkaHeaders.DLT_EXCEPTION_STACKTRACE, required = false) byte[] exStack
    ) {
        if (record.headers().lastHeader("X-Locally-Simulated") != null) {
            return;
        }
        var corrHeader = record.headers().lastHeader("X-Correlation-Id");
        String correlationId;
        if (corrHeader != null && corrHeader.value() != null) {
            correlationId = new String(corrHeader.value(), StandardCharsets.UTF_8);
        } else if (record.key() != null) {
            correlationId = record.key();
        } else {
            correlationId = "N/A";
        }
        String fqcn = exFqcn != null ? new String(exFqcn, StandardCharsets.UTF_8) : "StreamingProcessingException";
        String msg = exMsg != null ? new String(exMsg, StandardCharsets.UTF_8) : "Error definitivo en consumidor";
        String stack = exStack != null ? new String(exStack, StandardCharsets.UTF_8) : "";

        registrarEnDlt(
            TOPIC_PRINCIPAL,
            record.topic(),
            record.key(),
            record.value(),
            correlationId,
            fqcn,
            msg,
            stack
        );
    }

    public Map<String, Object> procesarMensaje(
        String topic,
        String key,
        String rawPayload,
        String headerCorrelationId,
        boolean enviarADltSiFalla
    ) {
        totalReceived.incrementAndGet();
        String correlationId = headerCorrelationId != null
            ? headerCorrelationId
            : (key != null ? key : UUID.randomUUID().toString());
        String prevMdc = MDC.get("correlationId");
        MDC.put("correlationId", correlationId);

        try {
            // Paso 1: Deserialización (Equivalente a ErrorHandlingDeserializer ante Poison Pill)
            EventoOrdenStreamingDto dto;
            try {
                dto = mapper.readValue(rawPayload, EventoOrdenStreamingDto.class);
            } catch (Exception ex) {
                logContextual(
                    "ERROR",
                    correlationId,
                    "Error de deserialización (Poison Pill) ID: " + correlationId + ", enviando a DLT: " + ex.getMessage()
                );
                if (enviarADltSiFalla) {
                    enviarADlt(topic, key, rawPayload, correlationId, ex);
                    return Map.of("status", "SENT_TO_DLT", "reason", "DeserializationException", "correlationId", correlationId);
                }
                throw new IllegalArgumentException("Poison pill / JSON inválido: " + ex.getMessage(), ex);
            }

            if (dto.correlationId() != null) {
                correlationId = dto.correlationId();
            } else if (headerCorrelationId != null) {
                correlationId = headerCorrelationId;
            } else if (!dto.messageId().isBlank()) {
                correlationId = dto.messageId();
            }
            MDC.put("correlationId", correlationId);

            String displayId = !dto.orderId().isBlank() ? dto.orderId() : dto.messageId();
            logContextual("INFO", correlationId, "Evento OrderCreated recibido ID: " + displayId);

            // Paso 2: Validación de Payload con JSR-380 (Bean Validation)
            if (validator != null) {
                Set<ConstraintViolation<EventoOrdenStreamingDto>> violations = validator.validate(dto);
                if (!violations.isEmpty()) {
                    String detalle = violations.stream()
                        .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                        .collect(Collectors.joining("; "));
                    ConstraintViolationException ex = new ConstraintViolationException("Payload inválido: " + detalle, violations);
                    logContextual(
                        "ERROR",
                        correlationId,
                        "Validación JSR-380 fallida ID: " + dto.messageId() + " -> " + detalle + ". Enviando a DLT."
                    );
                    if (enviarADltSiFalla) {
                        enviarADlt(topic, key, rawPayload, correlationId, ex);
                        return Map.of(
                            "status", "SENT_TO_DLT",
                            "reason", "ValidationException",
                            "detail", detalle,
                            "correlationId", correlationId
                        );
                    }
                    throw ex;
                }
            } else if (dto.messageId().isBlank()
                || dto.orderId().isBlank()
                || dto.packages() < 1
                || dto.amount() <= 0.0
                || !dto.customerEmail().contains("@")) {
                String detalle = "Payload inválido según reglas JSR-380";
                IllegalArgumentException ex = new IllegalArgumentException(detalle);
                logContextual("ERROR", correlationId, "Validación fallida ID: " + dto.messageId() + ", enviando a DLT.");
                if (enviarADltSiFalla) {
                    enviarADlt(topic, key, rawPayload, correlationId, ex);
                    return Map.of(
                        "status", "SENT_TO_DLT",
                        "reason", "ValidationException",
                        "detail", detalle,
                        "correlationId", correlationId
                    );
                }
                throw ex;
            }

            // Paso 3: Manejo de Errores Transitorios (Exponential Backoff) o Definitivos
            if ("TRANSIENT".equals(dto.simulateError())) {
                int attempts = transientRetryAttempts
                    .computeIfAbsent(dto.messageId(), k -> new AtomicInteger(0))
                    .incrementAndGet();
                if (attempts < 3) {
                    totalRetries.incrementAndGet();
                    logContextual(
                        "WARN",
                        correlationId,
                        "Fallo al procesar ID: " + dto.orderId() + ", reintentando (intento " + attempts + "/3)..."
                    );
                    if (!enviarADltSiFalla) {
                        throw new IllegalStateException("Fallo transitorio simulado (intento " + attempts + "/3)");
                    }
                    // Simula backoff exponencial corto (50ms, 100ms) en invocación síncrona de demostración
                    return procesarMensaje(topic, key, rawPayload, correlationId, true);
                }
                transientRetryAttempts.remove(dto.messageId());
                logContextual("INFO", correlationId, "Recuperado tras reintentos exponenciales para ID: " + dto.orderId());
            } else if ("PERMANENT".equals(dto.simulateError())) {
                for (int intento = 1; intento <= 3; intento++) {
                    totalRetries.incrementAndGet();
                    logContextual(
                        "WARN",
                        correlationId,
                        "Fallo al procesar ID: " + dto.orderId() + ", reintentando (intento " + intento + "/3)..."
                    );
                }
                IllegalStateException ex = new IllegalStateException(
                    "Error de negocio permanente: stock/crédito rechazado para orden " + dto.orderId()
                );
                logContextual("ERROR", correlationId, "Fallo definitivo ID: " + dto.orderId() + ", enviando a DLT");
                if (enviarADltSiFalla) {
                    enviarADlt(topic, key, rawPayload, correlationId, ex);
                    return Map.of("status", "SENT_TO_DLT", "reason", "MaxAttemptsExhausted", "correlationId", correlationId);
                }
                throw ex;
            }

            // Paso 4: Idempotencia del Consumidor (Check-then-Act sobre processed_messages)
            ProcessedMessageRegistro registro = new ProcessedMessageRegistro(
                dto.messageId(),
                dto.orderId(),
                topic
            );
            ProcessedMessageRegistro existente = processedMessages.putIfAbsent(dto.messageId(), registro);
            if (existente != null) {
                totalDuplicatesIgnored.incrementAndGet();
                logContextual(
                    "INFO",
                    correlationId,
                    "Idempotencia: mensaje duplicado ID: " + dto.messageId() + " ya existe en processed_messages -> Ignorado (f(f(x))=f(x))"
                );
                return Map.of("status", "DUPLICATE_IGNORED", "messageId", dto.messageId(), "correlationId", correlationId);
            }

            totalProcessed.incrementAndGet();
            logContextual(
                "INFO",
                correlationId,
                "Orden " + dto.orderId() + " procesada y confirmada en processed_messages (ID=" + dto.messageId() + ")"
            );
            return Map.of(
                "status", "PROCESSED",
                "messageId", dto.messageId(),
                "orderId", dto.orderId(),
                "correlationId", correlationId
            );
        } finally {
            if (prevMdc != null) {
                MDC.put("correlationId", prevMdc);
            } else {
                MDC.remove("correlationId");
            }
        }
    }

    public Map<String, Object> simularEscenario(SimulacionErrorRequest req) {
        String scenario = req.scenario().toLowerCase();
        String msgId = (req.messageId() != null && !req.messageId().isBlank())
            ? req.messageId()
            : "msg-" + UUID.randomUUID().toString().substring(0, 8);
        String orderId = (req.orderId() != null && !req.orderId().isBlank())
            ? req.orderId()
            : "ORD-" + ThreadLocalRandom.current().nextInt(1000, 10000);
        String corrId = "corr-" + UUID.randomUUID().toString().substring(0, 8);

        String payload = switch (scenario) {
            case "poison-pill" -> "{corrupt-json-enviar-texto-a-numerico";
            case "payload-invalido" -> mapper.writeValueAsString(new EventoOrdenStreamingDto(
                msgId,
                orderId,
                req.customerEmail() != null ? req.customerEmail() : "correo-invalido",
                req.packages() != null ? req.packages() : 0,
                req.amount() != null ? req.amount() : -10.0,
                null,
                corrId
            ));
            case "error-transitorio" -> mapper.writeValueAsString(new EventoOrdenStreamingDto(
                msgId,
                orderId,
                req.customerEmail() != null ? req.customerEmail() : "cliente@rutaexpress.cl",
                req.packages() != null ? req.packages() : 2,
                req.amount() != null ? req.amount() : 15000.0,
                "TRANSIENT",
                corrId
            ));
            case "error-definitivo-dlt" -> mapper.writeValueAsString(new EventoOrdenStreamingDto(
                msgId,
                orderId,
                req.customerEmail() != null ? req.customerEmail() : "cliente@rutaexpress.cl",
                req.packages() != null ? req.packages() : 2,
                req.amount() != null ? req.amount() : 15000.0,
                "PERMANENT",
                corrId
            ));
            case "duplicado" -> {
                String existingId = processedMessages.keySet().stream().findFirst().orElse(msgId);
                ProcessedMessageRegistro existingReg = processedMessages.get(existingId);
                String existingOrder = existingReg != null ? existingReg.orderId() : orderId;
                String json = mapper.writeValueAsString(new EventoOrdenStreamingDto(
                    existingId,
                    existingOrder,
                    "cliente@rutaexpress.cl",
                    1,
                    10000.0,
                    null,
                    corrId
                ));
                if (!processedMessages.containsKey(existingId)) {
                    procesarMensaje(TOPIC_PRINCIPAL, existingOrder, json, corrId, true);
                }
                yield json;
            }
            default -> mapper.writeValueAsString(new EventoOrdenStreamingDto(
                msgId,
                orderId,
                req.customerEmail() != null ? req.customerEmail() : "cliente@rutaexpress.cl",
                req.packages() != null ? req.packages() : 3,
                req.amount() != null ? req.amount() : 24500.0,
                null,
                corrId
            ));
        };

        // Publicar al tópico real si KafkaTemplate está disponible, y procesar localmente para reflejo instantáneo
        if (kafkaTemplate != null) {
            try {
                ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC_PRINCIPAL, orderId, payload);
                record.headers().add("X-Correlation-Id", corrId.getBytes(StandardCharsets.UTF_8));
                record.headers().add("X-Locally-Simulated", "true".getBytes(StandardCharsets.UTF_8));
                kafkaTemplate.send(record);
            } catch (Exception ignored) {
            }
        }

        Map<String, Object> resultado = procesarMensaje(TOPIC_PRINCIPAL, orderId, payload, corrId, true);
        return Map.of(
            "success", true,
            "scenario", scenario,
            "result", resultado,
            "state", estado()
        );
    }

    public List<DeadLetterMensajeDto> listarDlt() {
        return List.copyOf(dltStore);
    }

    public Map<String, Object> reprocesarDlt(String dltId) {
        List<DeadLetterMensajeDto> objetivos = (dltId == null || dltId.isBlank())
            ? dltStore.stream().filter(item -> !Boolean.TRUE.equals(item.reprocessed())).toList()
            : dltStore.stream().filter(item -> dltId.equals(item.dltId()) && !Boolean.TRUE.equals(item.reprocessed())).toList();

        int reprocesados = 0;
        for (DeadLetterMensajeDto item : objetivos) {
            String corregido = normalizarPayloadParaReproceso(item.payload(), item.correlationId());
            if (kafkaTemplate != null) {
                try {
                    ProducerRecord<String, String> record = new ProducerRecord<>(
                        item.originalTopic(),
                        item.key() != null ? item.key() : item.correlationId(),
                        corregido
                    );
                    record.headers().add("X-Correlation-Id", item.correlationId().getBytes(StandardCharsets.UTF_8));
                    record.headers().add("X-Locally-Simulated", "true".getBytes(StandardCharsets.UTF_8));
                    kafkaTemplate.send(record);
                } catch (Exception ignored) {
                }
            }
            procesarMensaje(item.originalTopic(), item.key(), corregido, item.correlationId(), false);
            dltStore.remove(item);
            dltStore.addFirst(item.withReprocessed(true));
            totalReprocessed.incrementAndGet();
            reprocesados++;
            logContextual(
                "INFO",
                item.correlationId(),
                "DLT reprocesado y re-inyectado a " + item.originalTopic() + " (dltId=" + item.dltId() + ")"
            );
        }

        return Map.of(
            "success", true,
            "reprocessedCount", reprocesados,
            "state", estado()
        );
    }

    public ErrorHandlingStateDto estado() {
        List<ProcessedMessageRegistro> recentProcessed = processedMessages.values().stream()
            .sorted(Comparator.comparing(ProcessedMessageRegistro::processedAt).reversed())
            .limit(30)
            .toList();
        List<DeadLetterMensajeDto> recentDlt = dltStore.stream().limit(30).toList();
        List<LogContextualDto> recentLogs = logHistory.stream().limit(40).toList();

        return new ErrorHandlingStateDto(
            TOPIC_PRINCIPAL,
            TOPIC_DLT,
            CONSUMER_GROUP,
            totalReceived.get(),
            totalProcessed.get(),
            totalDuplicatesIgnored.get(),
            totalRetries.get(),
            totalSentToDlt.get(),
            totalReprocessed.get(),
            recentProcessed,
            recentDlt,
            recentLogs
        );
    }

    private void enviarADlt(String topic, String key, String payload, String correlationId, Exception ex) {
        String fullStack = stackTraceToString(ex);
        String stack = fullStack.length() > 1200 ? fullStack.substring(0, 1200) : fullStack;
        String exMsg = ex.getMessage() != null ? ex.getMessage() : "";
        if (kafkaTemplate != null) {
            try {
                String dltTopic = topic + ".DLT";
                ProducerRecord<String, String> record = new ProducerRecord<>(
                    dltTopic,
                    key != null ? key : correlationId,
                    payload
                );
                record.headers().add("X-Correlation-Id", correlationId.getBytes(StandardCharsets.UTF_8));
                record.headers().add("X-Locally-Simulated", "true".getBytes(StandardCharsets.UTF_8));
                record.headers().add(KafkaHeaders.DLT_EXCEPTION_FQCN, ex.getClass().getName().getBytes(StandardCharsets.UTF_8));
                record.headers().add(KafkaHeaders.DLT_EXCEPTION_MESSAGE, exMsg.getBytes(StandardCharsets.UTF_8));
                record.headers().add(KafkaHeaders.DLT_EXCEPTION_STACKTRACE, stack.getBytes(StandardCharsets.UTF_8));
                kafkaTemplate.send(record);
            } catch (Exception ignored) {
            }
        }
        registrarEnDlt(
            topic,
            topic + ".DLT",
            key,
            payload,
            correlationId,
            ex.getClass().getSimpleName(),
            ex.getMessage() != null ? ex.getMessage() : "Error de procesamiento",
            stack
        );
    }

    private void registrarEnDlt(
        String originalTopic,
        String targetDltTopic,
        String key,
        String payload,
        String correlationId,
        String exClass,
        String exMessage,
        String stacktrace
    ) {
        totalSentToDlt.incrementAndGet();
        dltStore.addFirst(new DeadLetterMensajeDto(
            "dlt-" + UUID.randomUUID().toString().substring(0, 8),
            originalTopic,
            targetDltTopic,
            key,
            payload,
            correlationId,
            exClass,
            exMessage,
            stacktrace,
            null,
            false
        ));
        while (dltStore.size() > 50) {
            dltStore.removeLast();
        }
    }

    private String normalizarPayloadParaReproceso(String raw, String correlationId) {
        try {
            EventoOrdenStreamingDto dto = mapper.readValue(raw, EventoOrdenStreamingDto.class);
            return mapper.writeValueAsString(new EventoOrdenStreamingDto(
                !dto.messageId().isBlank() ? dto.messageId() : "msg-" + UUID.randomUUID().toString().substring(0, 8),
                !dto.orderId().isBlank() ? dto.orderId() : "ORD-REC-" + ThreadLocalRandom.current().nextInt(100, 1000),
                dto.customerEmail().contains("@") ? dto.customerEmail() : "recuperado@rutaexpress.cl",
                Math.max(1, dto.packages()),
                dto.amount() > 0.0 ? dto.amount() : 15000.0,
                null,
                dto.correlationId() != null ? dto.correlationId() : correlationId
            ));
        } catch (Exception ignored) {
            return mapper.writeValueAsString(new EventoOrdenStreamingDto(
                "msg-rec-" + UUID.randomUUID().toString().substring(0, 8),
                "ORD-REC-" + ThreadLocalRandom.current().nextInt(100, 1000),
                "recuperado@rutaexpress.cl",
                1,
                15000.0,
                null,
                correlationId
            ));
        }
    }

    private void logContextual(String level, String correlationId, String message) {
        switch (level) {
            case "WARN" -> logger.warn("[correlationId={}] {}", correlationId, message);
            case "ERROR" -> logger.error("[correlationId={}] {}", correlationId, message);
            default -> logger.info("[correlationId={}] {}", correlationId, message);
        }
        logHistory.addFirst(new LogContextualDto(level, correlationId, message));
        while (logHistory.size() > 80) {
            logHistory.removeLast();
        }
    }

    private String stackTraceToString(Throwable ex) {
        StringWriter sw = new StringWriter();
        ex.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }
}
