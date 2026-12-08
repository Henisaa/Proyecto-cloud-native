package com.rutaexpress.catalog.messaging;

import com.rutaexpress.catalog.config.RabbitNombres;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Productor de catalog: publica el resultado de cada comando en el exchange de eventos (topic)
 * con la clave catalog.capacity.<resultado>. Espera la confirmación del broker; si no llega,
 * lanza MensajeriaNoDisponibleException para que el consumidor reintente o envíe el comando a la DLQ.
 */
@Component
@ConditionalOnProperty(name = "app.rabbit.enabled", havingValue = "true", matchIfMissing = true)
public class CapacidadEventoPublicador {

    private static final Logger log = LoggerFactory.getLogger(CapacidadEventoPublicador.class);

    private final RabbitTemplate rabbitTemplate;
    private final RabbitNombres nombres;

    public CapacidadEventoPublicador(RabbitTemplate rabbitTemplate, RabbitNombres nombres) {
        this.rabbitTemplate = rabbitTemplate;
        this.nombres = nombres;
    }

    public void publicar(ResultadoCapacidad resultado) {
        String clave = switch (resultado.estado()) {
            case RESERVADA -> nombres.getRouting().getCapacityReserved();
            case RECHAZADA -> nombres.getRouting().getCapacityRejected();
            case LIBERADA -> nombres.getRouting().getCapacityReleased();
        };
        // eventId determinista: si el comando se reprocesa, el mismo evento se identifica igual.
        String eventId = resultado.commandId() + ":resultado";
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("shipmentId", resultado.shipmentId());
        payload.put("serviceId", resultado.serviceId());
        payload.put("result", resultado.estado().name());
        payload.put("vehicleType", resultado.vehicleType());
        payload.put("remainingCapacity", resultado.capacidadRestante());
        payload.put("detail", resultado.detalle());

        Map<String, Object> sobre = new LinkedHashMap<>();
        sobre.put("type", "catalog.capacity." + resultado.estado().name().toLowerCase(Locale.ROOT));
        sobre.put("eventId", eventId);
        sobre.put("timestamp", Instant.now().toString());
        sobre.put("traceId", resultado.commandId());
        sobre.put("correlationId", resultado.shipmentId());
        sobre.put("payload", payload);

        MessagePostProcessor identificar = mensaje -> {
            mensaje.getMessageProperties().setMessageId(eventId);
            return mensaje;
        };
        CorrelationData correlacion = new CorrelationData(eventId);
        try {
            rabbitTemplate.convertAndSend(nombres.getExchanges().getEvents(), clave, sobre, identificar, correlacion);
            CorrelationData.Confirm confirmacion = correlacion.getFuture().get(10, TimeUnit.SECONDS);
            if (!confirmacion.isAck() || correlacion.getReturned() != null) {
                throw new IllegalStateException(
                    "el broker no confirmó el evento (ack=" + confirmacion.isAck()
                        + ", sinRuta=" + (correlacion.getReturned() != null) + ")"
                );
            }
            log.info("Evento {} publicado en {} con routing key {}", eventId, nombres.getExchanges().getEvents(), clave);
        } catch (Exception ex) {
            throw new MensajeriaNoDisponibleException(
                "No se pudo publicar el resultado del comando " + resultado.commandId() + ": " + ex.getMessage(),
                ex
            );
        }
    }
}
