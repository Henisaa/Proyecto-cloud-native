package com.rutaexpress.shipments.mensajeria;

import com.rabbitmq.client.Channel;
import com.rutaexpress.shipments.configuracion.RabbitNombres;
import com.rutaexpress.shipments.dominio.Envio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * Consumidor de la cola de auditoría (q.rutaexpress.audit). Recibe los eventos de estado de los envíos y los
 * resultados de capacidad que publica catalog. Reglas de confiabilidad:
 *  - ACK solo cuando el evento quedó aplicado. JSON inválido o datos imposibles -> NACK sin requeue -> DLQ.
 *  - Fallos técnicos (base de datos, broker) -> reintentos acotados; si se agotan -> NACK sin requeue -> DLQ.
 */
@Component
@ConditionalOnProperty(name = "app.rabbit.enabled", havingValue = "true", matchIfMissing = true)
public class AuditoriaListener {

    private static final Logger log = LoggerFactory.getLogger(AuditoriaListener.class);

    private final AuditoriaEnvioService auditoria;
    private final MensajeriaPublicador mensajeria;
    private final RabbitNombres nombres;
    private final JsonMapper jsonMapper;

    public AuditoriaListener(
            AuditoriaEnvioService auditoria,
            MensajeriaPublicador mensajeria,
            RabbitNombres nombres,
            JsonMapper jsonMapper
    ) {
        this.auditoria = auditoria;
        this.mensajeria = mensajeria;
        this.nombres = nombres;
        this.jsonMapper = jsonMapper;
    }

    @RabbitListener(queues = "${app.rabbit.queues.audit.name}")
    public void onEvento(Message message, Channel channel) throws IOException {
        MessageProperties propiedades = message.getMessageProperties();
        long etiqueta = propiedades.getDeliveryTag();
        String clave = propiedades.getReceivedRoutingKey() != null ? propiedades.getReceivedRoutingKey() : "";
        try {
            JsonNode sobre = leer(message.getBody());
            if (clave.startsWith(nombres.getRouting().getShipmentStatusPrefix())) {
                reintentar(() -> {
                    auditoria.registrarEstado(sobre, clave);
                    return null;
                });
            } else if (clave.startsWith(nombres.getRouting().getCapacityResultPrefix())) {
                ResultadoAplicado aplicado = reintentar(() -> auditoria.aplicarResultadoCapacidad(sobre, clave));
                Envio envio = aplicado.envio();
                if (aplicado.accion() == AccionPosterior.COMPENSAR && envio != null) {
                    // La reserva llegó después de cancelar el envío: se devuelve el cupo. El estado
                    // LIBERACION_PENDIENTE ya quedó guardado; si esta publicación falla, el reconciliador la reenvía.
                    // El commandId deriva del comando de reserva, así un reenvío no libera dos veces.
                    String comandoReserva = IdsComando.commandIdDeResultado(aplicado.eventId());
                    reintentar(() -> {
                        mensajeria.solicitarLiberacion(envio, IdsComando.compensacion(comandoReserva));
                        return null;
                    });
                } else if (aplicado.accion() == AccionPosterior.NOTIFICAR_RECHAZO && envio != null) {
                    reintentar(() -> {
                        mensajeria.enviarEmailEstado(
                                envio,
                                "No hay capacidad para tu envío " + envio.getTrackingCode(),
                                "No pudimos reservar capacidad para tu envío " + envio.getTrackingCode() + ". "
                                        + "Nuestro equipo lo revisará y te contactaremos.",
                                IdsComando.avisoRechazo(aplicado.eventId())
                        );
                        return null;
                    });
                }
            } else {
                throw new MensajeNoRecuperableException("Routing key sin manejador en la auditoría: '" + clave + "'");
            }
            channel.basicAck(etiqueta, false);
        } catch (MensajeNoRecuperableException ex) {
            rechazar(channel, etiqueta, clave, propiedades.getMessageId(), "no recuperable", ex);
        } catch (RuntimeException ex) {
            rechazar(channel, etiqueta, clave, propiedades.getMessageId(), "reintentos agotados", ex);
        }
    }

    private JsonNode leer(byte[] cuerpo) {
        try {
            return jsonMapper.readTree(cuerpo);
        } catch (JacksonException ex) {
            throw new MensajeNoRecuperableException("El evento no es JSON válido: " + ex.getMessage(), ex);
        }
    }

    private <T> T reintentar(Supplier<T> accion) {
        RabbitNombres.Consumidor politica = nombres.getConsumer();
        RuntimeException ultimo = null;
        for (int intento = 0; intento < politica.getMaxAttempts(); intento++) {
            try {
                return accion.get();
            } catch (MensajeNoRecuperableException ex) {
                throw ex;
            } catch (IllegalArgumentException ex) {
                throw new MensajeNoRecuperableException("Datos de evento no válidos: " + ex.getMessage(), ex);
            } catch (RuntimeException ex) {
                ultimo = ex;
                log.warn("Intento {} de {} fallido: {}", intento + 1, politica.getMaxAttempts(), ex.getMessage());
                if (intento < politica.getMaxAttempts() - 1) {
                    try {
                        Thread.sleep(politica.getInitialIntervalMs() * (1L << intento));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Interrumpido esperando reintento", ie);
                    }
                }
            }
        }
        throw ultimo != null ? ultimo : new IllegalStateException("Sin intentos configurados");
    }

    private void rechazar(
            Channel channel,
            long etiqueta,
            String clave,
            String mensajeId,
            String motivo,
            RuntimeException causa
    ) throws IOException {
        channel.basicNack(etiqueta, false, false);
        log.error(
                "Evento de auditoría enviado a la DLQ ({}): routingKey={} messageId={} causa={}",
                motivo,
                clave,
                mensajeId != null ? mensajeId : "-",
                causa.getMessage(),
                causa
        );
    }
}
