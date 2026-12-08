package com.rutaexpress.shipments.mensajeria;

import com.rabbitmq.client.Channel;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Consumidor de la DLQ de auditoría: registra en logs cada mensaje no entregado con su motivo (x-death),
 * la cola de origen y el cuerpo. RABBIT_DLQ_CONSUMER_ENABLED=false deja los mensajes en la DLQ para inspección.
 */
@Component
@ConditionalOnProperty(name = "app.rabbit.enabled", havingValue = "true", matchIfMissing = true)
public class DeadLetterRegistro {

    private static final Logger log = LoggerFactory.getLogger(DeadLetterRegistro.class);
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");

    private final Counter contador;

    public DeadLetterRegistro(MeterRegistry registry) {
        this.contador = Counter.builder("rutaexpress.shipments.dlq.messages")
                .description("Eventos de auditoría que llegaron a la DLQ")
                .register(registry);
    }

    @RabbitListener(
            queues = "${app.rabbit.queues.audit.dlq}",
            autoStartup = "${app.rabbit.dlq.auto-startup:true}"
    )
    public void registrar(Message message, Channel channel) throws IOException {
        MessageProperties propiedades = message.getMessageProperties();
        Map<?, ?> muerte = null;
        Object xDeath = propiedades.getHeaders().get("x-death");
        if (xDeath instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof Map<?, ?> map) {
            muerte = map;
        }
        contador.increment();
        log.error(
                "Mensaje no entregado: motivo={} colaOrigen={} routingKeyOriginal={} messageId={} extracto={}",
                muerte != null && muerte.get("reason") != null ? muerte.get("reason") : "desconocido",
                muerte != null && muerte.get("queue") != null ? muerte.get("queue") : "desconocida",
                muerte != null && muerte.get("routing-keys") != null ? muerte.get("routing-keys") : propiedades.getReceivedRoutingKey(),
                propiedades.getMessageId() != null ? propiedades.getMessageId() : "-",
                extractoEnmascarado(message.getBody())
        );
        channel.basicAck(propiedades.getDeliveryTag(), false);
    }

    /** Extracto corto sin correos: el log guarda lo necesario para diagnosticar, no datos personales completos. */
    private String extractoEnmascarado(byte[] cuerpo) {
        String texto = new String(cuerpo, StandardCharsets.UTF_8);
        String extracto = texto.length() <= 300 ? texto : texto.substring(0, 300);
        return EMAIL_PATTERN.matcher(extracto).replaceAll("***@***");
    }
}
