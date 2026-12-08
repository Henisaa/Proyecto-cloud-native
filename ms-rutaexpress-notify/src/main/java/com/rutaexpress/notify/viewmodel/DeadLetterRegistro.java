package com.rutaexpress.notify.viewmodel;

import com.rabbitmq.client.Channel;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Consumidor de la DLQ de notificaciones. Registra en logs cada mensaje no entregado con su motivo,
 * la cola y la routing key de origen, y cuenta la llegada en la métrica rutaexpress.notify.dlq.messages.
 * Se puede detener con RABBIT_DLQ_CONSUMER_ENABLED=false para inspeccionar la DLQ desde el Management UI.
 */
@Component
public class DeadLetterRegistro {

	private static final Logger log = LoggerFactory.getLogger(DeadLetterRegistro.class);
	private static final Pattern EMAIL_PATTERN = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");

	private final Counter contador;

	public DeadLetterRegistro(MeterRegistry registry) {
		this.contador = Counter.builder("rutaexpress.notify.dlq.messages")
			.description("Mensajes que llegaron a la DLQ de notificaciones")
			.register(registry);
	}

	@RabbitListener(
		queues = "${app.rabbit.queues.notification.dlq}",
		autoStartup = "${app.rabbit.dlq.auto-startup:true}"
	)
	public void registrar(Message message, Channel channel) throws IOException {
		MessageProperties propiedades = message.getMessageProperties();
		Map<?, ?> muerte = extraerPrimeraMuerte(propiedades.getHeaders().get("x-death"));
		contador.increment();
		log.error(
			"Mensaje no entregado en {}: motivo={} colaOrigen={} routingKeyOriginal={} messageId={} extracto={}",
			propiedades.getConsumerQueue(),
			muerte != null && muerte.get("reason") != null ? muerte.get("reason") : "desconocido",
			muerte != null && muerte.get("queue") != null ? muerte.get("queue") : "desconocida",
			muerte != null && muerte.get("routing-keys") != null ? muerte.get("routing-keys") : propiedades.getReceivedRoutingKey(),
			propiedades.getMessageId() != null ? propiedades.getMessageId() : "-",
			extractoEnmascarado(message.getBody())
		);
		channel.basicAck(propiedades.getDeliveryTag(), false);
	}

	private Map<?, ?> extraerPrimeraMuerte(Object xDeath) {
		if (xDeath instanceof List<?> lista && !lista.isEmpty() && lista.getFirst() instanceof Map<?, ?> mapa) {
			return mapa;
		}
		return null;
	}

	/** Extracto corto sin correos: el log guarda lo necesario para diagnosticar, no datos personales completos. */
	private String extractoEnmascarado(byte[] cuerpo) {
		String texto = new String(cuerpo, StandardCharsets.UTF_8);
		String recorte = texto.length() > 300 ? texto.substring(0, 300) : texto;
		return EMAIL_PATTERN.matcher(recorte).replaceAll("***@***");
	}
}
