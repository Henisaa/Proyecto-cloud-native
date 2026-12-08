package com.rutaexpress.catalog.messaging;

import com.rabbitmq.client.Channel;
import com.rutaexpress.catalog.config.RabbitNombres;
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
 * Consumidor de la cola de comandos de capacidad (q.rutaexpress.command).
 * Flujo por mensaje:
 *   1. Interpretar y validar el sobre. Si es inválido -> NACK sin requeue (DLQ) de inmediato.
 *   2. Aplicar el comando en la base de datos (idempotente) con reintentos acotados si falla por causa técnica.
 *   3. Publicar el resultado en el exchange de eventos, también con reintentos acotados.
 *   4. ACK solo cuando el resultado quedó registrado y publicado. Si algo se agota -> NACK sin requeue (DLQ).
 */
@Component
@ConditionalOnProperty(name = "app.rabbit.enabled", havingValue = "true", matchIfMissing = true)
public class CapacidadComandoListener {

    private static final Logger log = LoggerFactory.getLogger(CapacidadComandoListener.class);

    private final CapacidadComandoProcesador procesador;
    private final CapacidadEventoPublicador publicador;
    private final RabbitNombres nombres;
    private final JsonMapper jsonMapper;

    public CapacidadComandoListener(
        CapacidadComandoProcesador procesador,
        CapacidadEventoPublicador publicador,
        RabbitNombres nombres,
        JsonMapper jsonMapper
    ) {
        this.procesador = procesador;
        this.publicador = publicador;
        this.nombres = nombres;
        this.jsonMapper = jsonMapper;
    }

    @RabbitListener(queues = "${app.rabbit.queues.command.name}")
    public void onComando(Message message, Channel channel) throws IOException {
        MessageProperties propiedades = message.getMessageProperties();
        long etiqueta = propiedades.getDeliveryTag();
        String clave = propiedades.getReceivedRoutingKey() != null ? propiedades.getReceivedRoutingKey() : "";
        try {
            ComandoCapacidad comando = interpretar(clave, message.getBody());
            ResultadoCapacidad resultado = reintentar(() -> procesador.procesar(comando));
            reintentar(() -> {
                publicador.publicar(resultado);
                return null;
            });
            channel.basicAck(etiqueta, false);
        } catch (MensajeNoRecuperableException ex) {
            rechazar(channel, etiqueta, clave, propiedades.getMessageId(), "no recuperable", ex);
        } catch (RuntimeException ex) {
            rechazar(channel, etiqueta, clave, propiedades.getMessageId(), "reintentos agotados", ex);
        }
    }

    private ComandoCapacidad interpretar(String clave, byte[] cuerpo) {
        TipoComando tipo;
        if (clave.equals(nombres.getRouting().getCapacityReserve())) {
            tipo = TipoComando.RESERVAR;
        } else if (clave.equals(nombres.getRouting().getCapacityRelease())) {
            tipo = TipoComando.LIBERAR;
        } else {
            throw new MensajeNoRecuperableException("Routing key de comando desconocida: '" + clave + "'");
        }

        JsonNode sobre;
        try {
            sobre = jsonMapper.readTree(cuerpo);
        } catch (JacksonException ex) {
            throw new MensajeNoRecuperableException("El comando no es JSON válido: " + ex.getMessage(), ex);
        }

        String commandId = sobre.path("eventId").asString("");
        if (commandId.isBlank()) {
            throw new MensajeNoRecuperableException("El comando no trae eventId");
        }
        JsonNode payload = sobre.get("payload");
        if (payload == null) {
            throw new MensajeNoRecuperableException("El comando no trae payload");
        }

        PayloadComandoCapacidad datos;
        try {
            datos = jsonMapper.readValue(payload.toString(), PayloadComandoCapacidad.class);
        } catch (JacksonException ex) {
            throw new MensajeNoRecuperableException(
                "El payload del comando " + commandId + " no es válido: " + ex.getMessage(),
                ex
            );
        }

        if (datos.shipmentId().isBlank() || datos.zone().isBlank() || datos.serviceId() <= 0
            || datos.packagesCount() < 1 || datos.weightKg() <= 0.0 || datos.volumeM3() <= 0.0
        ) {
            throw new MensajeNoRecuperableException(
                "Comando " + commandId + " con datos fuera de rango para el envío '" + datos.shipmentId() + "'"
            );
        }

        return new ComandoCapacidad(
            commandId,
            tipo,
            datos.shipmentId(),
            datos.serviceId(),
            datos.zone(),
            datos.vehicleType(),
            datos.packagesCount(),
            datos.weightKg(),
            datos.volumeM3()
        );
    }

    /** Solo se reintentan fallos recuperables; los datos inválidos se rechazan al primer intento. */
    private <T> T reintentar(Supplier<T> accion) {
        RabbitNombres.Consumidor politica = nombres.getConsumer();
        RuntimeException ultimo = null;
        for (int intento = 0; intento < politica.getMaxAttempts(); intento++) {
            try {
                return accion.get();
            } catch (MensajeNoRecuperableException ex) {
                throw ex;
            } catch (IllegalArgumentException ex) {
                throw new MensajeNoRecuperableException("Datos no válidos para catalog: " + ex.getMessage(), ex);
            } catch (RuntimeException ex) {
                ultimo = ex;
                log.warn("Intento {} de {} fallido: {}", intento + 1, politica.getMaxAttempts(), ex.getMessage());
                if (intento < politica.getMaxAttempts() - 1) {
                    try {
                        Thread.sleep(politica.getInitialIntervalMs() * (1L << intento));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw ex;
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
            "Comando de capacidad enviado a la DLQ ({}): routingKey={} messageId={} causa={}",
            motivo, clave, mensajeId != null ? mensajeId : "-", causa.getMessage(), causa
        );
    }
}
