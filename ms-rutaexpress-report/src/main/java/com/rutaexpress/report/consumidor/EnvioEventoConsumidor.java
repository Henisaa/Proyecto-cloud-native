package com.rutaexpress.report.consumidor;

import com.rutaexpress.report.dominio.EnvioEventoKafka;
import com.rutaexpress.report.repositorio.ReporteEnvioRepositorio;
import com.rutaexpress.report.servicio.ReporteSnapshotServicio;
import jakarta.validation.Validator;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;

@Component
public class EnvioEventoConsumidor {

    private static final Logger logger = LoggerFactory.getLogger(EnvioEventoConsumidor.class);

    private final ReporteSnapshotServicio reporteSnapshotServicio;
    private final ObjectMapper objectMapper;

    @Autowired
    public EnvioEventoConsumidor(
            ReporteSnapshotServicio reporteSnapshotServicio,
            ObjectMapper objectMapper
    ) {
        this.reporteSnapshotServicio = reporteSnapshotServicio;
        this.objectMapper = objectMapper;
    }

    public EnvioEventoConsumidor(
            ReporteEnvioRepositorio repositorio,
            ObjectMapper objectMapper,
            Validator validator
    ) {
        this(new ReporteSnapshotServicio(repositorio, validator), objectMapper);
    }

    public EnvioEventoConsumidor(
            ReporteEnvioRepositorio repositorio,
            ObjectMapper objectMapper
    ) {
        this(repositorio, objectMapper, null);
    }

    @KafkaListener(
            topics = {"shipments.events"},
            groupId = "${spring.kafka.consumer.group-id:ms-rutaexpress-report-group}",
            concurrency = "${app.kafka.listener.concurrency:3}"
    )
    public void consumirRegistro(ConsumerRecord<String, String> registro) {
        Header header = registro.headers().lastHeader("X-Correlation-Id");
        String headerCorrelation = (header != null && header.value() != null)
                ? new String(header.value(), StandardCharsets.UTF_8)
                : null;
        procesarPayload(registro.value(), headerCorrelation, registro.partition(), registro.offset());
    }

    public void consumirEventoEnvio(String mensaje) {
        procesarPayload(mensaje, null, null, null);
    }

    private void procesarPayload(String mensaje, String headerCorrelation, Integer partition, Long offset) {
        String previousMdc = MDC.get("correlationId");
        try {
            EnvioEventoKafka evento = objectMapper.readValue(mensaje, EnvioEventoKafka.class);
            String correlationId = firstNonNull(headerCorrelation, evento.correlationId(), evento.eventId(), evento.shipmentId());
            MDC.put("correlationId", correlationId);

            logger.info(
                    "Evento recibido ID: {} (shipment={}, estado={}, particion={}, offset={})",
                    evento.eventId() != null ? evento.eventId() : correlationId,
                    evento.shipmentId(),
                    evento.status(),
                    partition != null ? partition : -1,
                    offset != null ? offset : -1L
            );

            reporteSnapshotServicio.procesarSnapshot(evento, correlationId);
        } catch (Exception e) {
            logger.error("Error al procesar evento de envio Kafka: {}", e.getMessage(), e);
            throw e;
        } finally {
            if (previousMdc != null) {
                MDC.put("correlationId", previousMdc);
            } else {
                MDC.remove("correlationId");
            }
        }
    }

    private static String firstNonNull(String... values) {
        for (String value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }
}
