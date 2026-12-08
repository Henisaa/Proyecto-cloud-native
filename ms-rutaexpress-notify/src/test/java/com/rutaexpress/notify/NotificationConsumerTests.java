package com.rutaexpress.notify;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.rabbitmq.client.Channel;
import com.rutaexpress.notify.config.NotificationProperties;
import com.rutaexpress.notify.config.RabbitNombres;
import com.rutaexpress.notify.viewmodel.EmailNotificationViewModel;
import com.rutaexpress.notify.viewmodel.EventoEnProcesoException;
import com.rutaexpress.notify.viewmodel.NotificationConsumerViewModel;
import com.rutaexpress.notify.viewmodel.WarehouseNotificationViewModel;
import jakarta.validation.ConstraintViolationException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

class NotificationConsumerTests {

	private final EmailNotificationViewModel email = mock(EmailNotificationViewModel.class);
	private final WarehouseNotificationViewModel almacen = mock(WarehouseNotificationViewModel.class);
	private final Channel canal = mock(Channel.class);
	private final JsonMapper mapper = JsonMapper.builder().findAndAddModules().build();

	@Test
	void confirmaConAckUnCorreoProcesadoCorrectamente() throws Exception {
		consumidor(3).onNotification(mensaje(42, "notification.email.send", correo()), canal);

		verify(email).notifyRecipient(any());
		verify(canal).basicAck(42, false);
		verify(canal, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
	}

	@Test
	void enrutaCadaRoutingKeyAlManejadorDeSuTipo() throws Exception {
		consumidor(1).onNotification(mensaje(7, "notification.warehouse.ticket", ticket()), canal);
		consumidor(1).onNotification(mensaje(8, "notification.label.generate", etiqueta()), canal);

		verify(almacen).sendTicket(any());
		verify(almacen).sendLabel(any());
		verify(canal).basicAck(7, false);
		verify(canal).basicAck(8, false);
	}

	@Test
	void unJsonInvalidoSeRechazaSinReencolarYSinReintentar() throws Exception {
		consumidor(3).onNotification(
			mensaje(43, "notification.email.send", "{no es json".getBytes(StandardCharsets.UTF_8)),
			canal
		);

		verifyNoInteractions(email);
		verify(canal).basicNack(43, false, false);
		verify(canal, never()).basicAck(anyLong(), anyBoolean());
	}

	@Test
	void unaRoutingKeyDesconocidaSeRechazaSinReencolar() throws Exception {
		consumidor(3).onNotification(mensaje(44, "notification.desconocido", correo()), canal);

		verify(canal).basicNack(44, false, false);
		verifyNoInteractions(email, almacen);
	}

	@Test
	void datosQueNoCumplenLaValidacionNoSeReintentan() throws Exception {
		doThrow(new ConstraintViolationException("destinatario vacío", Set.of()))
			.when(email).notifyRecipient(any());

		consumidor(3).onNotification(mensaje(45, "notification.email.send", correo()), canal);

		verify(email, times(1)).notifyRecipient(any());
		verify(canal).basicNack(45, false, false);
	}

	@Test
	void unFalloRecuperableSeReintentaDeFormaAcotadaYLuegoVaALaDlq() throws Exception {
		doThrow(new IllegalStateException("SMTP caído")).when(email).notifyRecipient(any());

		consumidor(3).onNotification(mensaje(46, "notification.email.send", correo()), canal);

		verify(email, times(3)).notifyRecipient(any());
		verify(canal).basicNack(46, false, false);
		verify(canal, never()).basicAck(anyLong(), anyBoolean());
	}

	@Test
	void unEventoEnProcesoEnOtroConsumidorSeReencolaSinIrALaDlq() throws Exception {
		doThrow(new EventoEnProcesoException("evt-proceso")).when(email).notifyRecipient(any());

		consumidor(3).onNotification(mensaje(47, "notification.email.send", correo()), canal);

		verify(email, times(1)).notifyRecipient(any());
		verify(canal).basicNack(47, false, true);
		verify(canal, never()).basicNack(47, false, false);
		verify(canal, never()).basicAck(anyLong(), anyBoolean());
	}

	private NotificationConsumerViewModel consumidor(int maxAttempts) {
		NotificationProperties props = new NotificationProperties();
		props.setFrom("no-reply@rutaexpress.local");
		props.getRetry().setMaxAttempts(maxAttempts);
		props.getRetry().setInitialInterval(0);
		props.getRetry().setMaxInterval(0);
		return new NotificationConsumerViewModel(email, almacen, props, new RabbitNombres(), mapper);
	}

	private String correo() {
		return sobre(
			"EmailNotification",
			Map.of(
				"shipmentId", "RX-1",
				"recipientEmail", "cliente@example.com",
				"recipientName", "Ana",
				"subject", "Envío en ruta",
				"message", "Mensaje"
			)
		);
	}

	private String ticket() {
		return sobre(
			"WarehouseTicket",
			Map.of(
				"shipmentId", "RX-1",
				"warehouseEmail", "bodega@example.com",
				"recipientName", "Ana",
				"recipientAddress", "Calle 1",
				"serviceName", "EXPRESS",
				"packageDescription", "1 paquete"
			)
		);
	}

	private String etiqueta() {
		return sobre(
			"ShippingLabel",
			Map.of(
				"shipmentId", "RX-1",
				"warehouseEmail", "bodega@example.com",
				"recipientName", "Ana",
				"recipientAddress", "Calle 1",
				"trackingCode", "RX-ABC12345"
			)
		);
	}

	private String sobre(String tipo, Map<String, Object> payload) {
		return mapper.writeValueAsString(
			Map.of(
				"type", tipo,
				"eventId", "evt-" + tipo,
				"timestamp", "2026-09-10T12:00:00Z",
				"traceId", "trace-1",
				"correlationId", "correlation-1",
				"payload", payload
			)
		);
	}

	private Message mensaje(long etiqueta, String clave, String cuerpo) {
		return mensaje(etiqueta, clave, cuerpo.getBytes(StandardCharsets.UTF_8));
	}

	private Message mensaje(long etiqueta, String clave, byte[] cuerpo) {
		MessageProperties properties = new MessageProperties();
		properties.setDeliveryTag(etiqueta);
		properties.setReceivedRoutingKey(clave);
		properties.setContentType("application/json");
		properties.setMessageId("msg-" + etiqueta);
		return new Message(cuerpo, properties);
	}
}
