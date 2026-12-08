package com.rutaexpress.notify.viewmodel;

import com.rabbitmq.client.Channel;
import com.rutaexpress.notify.config.NotificationProperties;
import com.rutaexpress.notify.config.RabbitNombres;
import com.rutaexpress.notify.model.EmailNotification;
import com.rutaexpress.notify.model.EventEnvelope;
import com.rutaexpress.notify.model.ShippingLabel;
import com.rutaexpress.notify.model.WarehouseTicket;
import jakarta.validation.ConstraintViolationException;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumidor del dominio de notificaciones. Una cola (q.rutaexpress.notification) recibe tres tipos de mensaje,
 * que se despachan por routing key. Reglas de confiabilidad:
 *  - ACK manual solo después de procesar con éxito.
 *  - Error no recuperable (JSON inválido, datos que no cumplen la validación, routing key desconocida):
 *    NACK sin requeue de inmediato, sin reintentos.
 *  - Error recuperable (SMTP, Redis, red): reintentos acotados con backoff; si se agotan, NACK sin requeue.
 *  - Todo NACK sin requeue deja el mensaje en la DLQ de la cola, donde DeadLetterRegistro lo registra en logs.
 *  - Evento en proceso en otro consumidor: no es un fallo. Pausa breve y NACK con requeue; al reentregarse será
 *    duplicado o procesable.
 */
@Component
public class NotificationConsumerViewModel {

	private static final Logger log = LoggerFactory.getLogger(NotificationConsumerViewModel.class);

	/** Pausa antes de reencolar un evento que otro consumidor tiene en proceso (ver PROCESSING_TTL). */
	private static final long PAUSA_EN_PROCESO_MS = 1000L;

	private static final TypeReference<EventEnvelope<EmailNotification>> EMAIL_ENVELOPE_TYPE = new TypeReference<>() {};
	private static final TypeReference<EventEnvelope<WarehouseTicket>> TICKET_ENVELOPE_TYPE = new TypeReference<>() {};
	private static final TypeReference<EventEnvelope<ShippingLabel>> LABEL_ENVELOPE_TYPE = new TypeReference<>() {};

	private final EmailNotificationViewModel emailViewModel;
	private final WarehouseNotificationViewModel warehouseViewModel;
	private final NotificationProperties properties;
	private final RabbitNombres nombres;
	private final JsonMapper jsonMapper;

	public NotificationConsumerViewModel(
		EmailNotificationViewModel emailViewModel,
		WarehouseNotificationViewModel warehouseViewModel,
		NotificationProperties properties,
		RabbitNombres nombres,
		JsonMapper jsonMapper
	) {
		this.emailViewModel = emailViewModel;
		this.warehouseViewModel = warehouseViewModel;
		this.properties = properties;
		this.nombres = nombres;
		this.jsonMapper = jsonMapper;
	}

	@RabbitListener(queues = "${app.rabbit.queues.notification.name}")
	public void onNotification(Message message, Channel channel) throws IOException {
		MessageProperties propiedades = message.getMessageProperties();
		long etiqueta = propiedades.getDeliveryTag();
		String clave = propiedades.getReceivedRoutingKey() != null ? propiedades.getReceivedRoutingKey() : "";
		try {
			despachar(clave, message.getBody());
			channel.basicAck(etiqueta, false);
		} catch (MensajeNoRecuperableException ex) {
			rechazarSinReencolar(channel, etiqueta, clave, propiedades.getMessageId(), "no recuperable", ex);
		} catch (EventoEnProcesoException ex) {
			// Otro consumidor lo está procesando: no es un fallo. Se reencola tras una pausa para no girar en vacío.
			esperar(PAUSA_EN_PROCESO_MS);
			channel.basicNack(etiqueta, false, true);
			log.info(
				"Evento en proceso en otro consumidor; se reencola: routingKey={} messageId={}",
				clave,
				propiedades.getMessageId() != null ? propiedades.getMessageId() : "-"
			);
		} catch (RuntimeException ex) {
			rechazarSinReencolar(channel, etiqueta, clave, propiedades.getMessageId(), "reintentos agotados", ex);
		}
	}

	private void despachar(String clave, byte[] cuerpo) {
		if (clave.equals(nombres.getRouting().getNotificationEmail())) {
			EventEnvelope<EmailNotification> sobre = leerSobre(cuerpo, EMAIL_ENVELOPE_TYPE, "EmailNotification");
			reintentar(() -> emailViewModel.notifyRecipient(sobre));
		} else if (clave.equals(nombres.getRouting().getNotificationTicket())) {
			EventEnvelope<WarehouseTicket> sobre = leerSobre(cuerpo, TICKET_ENVELOPE_TYPE, "WarehouseTicket");
			reintentar(() -> warehouseViewModel.sendTicket(sobre));
		} else if (clave.equals(nombres.getRouting().getNotificationLabel())) {
			EventEnvelope<ShippingLabel> sobre = leerSobre(cuerpo, LABEL_ENVELOPE_TYPE, "ShippingLabel");
			reintentar(() -> warehouseViewModel.sendLabel(sobre));
		} else {
			throw new MensajeNoRecuperableException("No hay manejador para la routing key '" + clave + "'");
		}
	}

	private <T> EventEnvelope<T> leerSobre(byte[] cuerpo, TypeReference<EventEnvelope<T>> tipo, String nombreTipo) {
		try {
			return jsonMapper.readValue(cuerpo, tipo);
		} catch (JacksonException ex) {
			throw new MensajeNoRecuperableException(
				"Mensaje JSON no válido para " + nombreTipo + ": " + ex.getMessage(),
				ex
			);
		}
	}

	/** Solo se reintentan fallos recuperables. Los datos inválidos se descartan al primer intento. */
	private void reintentar(Runnable accion) {
		NotificationProperties.Retry politica = properties.getRetry();
		RuntimeException ultimo = null;
		for (int intento = 0; intento < politica.getMaxAttempts(); intento++) {
			try {
				accion.run();
				return;
			} catch (MensajeNoRecuperableException | EventoEnProcesoException ex) {
				throw ex;
			} catch (IllegalArgumentException | ConstraintViolationException ex) {
				throw new MensajeNoRecuperableException("Datos de notificación no válidos: " + ex.getMessage(), ex);
			} catch (RuntimeException ex) {
				ultimo = ex;
				log.warn("Intento {} de {} fallido: {}", intento + 1, politica.getMaxAttempts(), ex.getMessage());
				if (intento < politica.getMaxAttempts() - 1) {
					esperar(politica.delayBefore(intento));
				}
			}
		}
		if (ultimo != null) {
			throw ultimo;
		}
		throw new IllegalStateException("Sin intentos configurados");
	}

	private void esperar(long milisegundos) {
		if (milisegundos <= 0) {
			return;
		}
		try {
			Thread.sleep(milisegundos);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Hilo interrumpido durante espera de reintento", ex);
		}
	}

	private void rechazarSinReencolar(
		Channel channel,
		long etiqueta,
		String clave,
		String mensajeId,
		String motivo,
		RuntimeException causa
	) throws IOException {
		channel.basicNack(etiqueta, false, false);
		log.error(
			"Notificación enviada a la DLQ ({}): routingKey={} messageId={} causa={}",
			motivo,
			clave,
			mensajeId != null ? mensajeId : "-",
			causa.getMessage(),
			causa
		);
	}
}
