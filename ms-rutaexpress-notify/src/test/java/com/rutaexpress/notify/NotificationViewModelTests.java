package com.rutaexpress.notify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.rutaexpress.notify.model.ClaimResult;
import com.rutaexpress.notify.model.EmailNotification;
import com.rutaexpress.notify.model.EventEnvelope;
import com.rutaexpress.notify.model.IdempotencyStore;
import com.rutaexpress.notify.model.ShippingLabel;
import com.rutaexpress.notify.model.WarehouseTicket;
import com.rutaexpress.notify.view.EmailNotificationView;
import com.rutaexpress.notify.view.PdfNotificationView;
import com.rutaexpress.notify.view.PushNotificationView;
import com.rutaexpress.notify.viewmodel.EmailNotificationViewModel;
import com.rutaexpress.notify.viewmodel.WarehouseNotificationViewModel;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NotificationViewModelTests {

	private final EmailNotificationView emailView = mock(EmailNotificationView.class);
	private final PushNotificationView pushView = mock(PushNotificationView.class);
	private final InMemoryIdempotencyStore idempotency = new InMemoryIdempotencyStore();
	private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

	@Test
	void entregaCorreoYPushUnaSolaVezPorEventId() {
		EmailNotificationViewModel viewModel = new EmailNotificationViewModel(emailView, pushView, idempotency, validator);
		EmailNotification notification = new EmailNotification(
			"SHP-1",
			"cliente@example.com",
			"Ana",
			"Envío en ruta",
			"Tu envío está en camino",
			"device-token"
		);
		EventEnvelope<EmailNotification> event = envelope("event-1", notification);

		viewModel.notifyRecipient(event);
		viewModel.notifyRecipient(event);

		verify(emailView).send(notification);
		verify(pushView).send("SHP-1", "device-token", "Envío en ruta", "Tu envío está en camino");
		assertThat(idempotency.completed).containsExactly("event-1");
	}

	@Test
	void liberaLaClaveCuandoElEnvioFallaParaPermitirElReintento() {
		doThrow(new IllegalStateException("SMTP caído")).when(emailView).send(any());
		EmailNotificationViewModel viewModel = new EmailNotificationViewModel(emailView, pushView, idempotency, validator);
		EventEnvelope<EmailNotification> event = envelope(
			"event-2",
			new EmailNotification("SHP-2", "cliente@example.com", "Ana", "Estado", "Mensaje", null)
		);

		assertThatThrownBy(() -> viewModel.notifyRecipient(event))
			.isInstanceOf(IllegalStateException.class);

		assertThat(idempotency.claim("event-2")).isEqualTo(ClaimResult.ACQUIRED);
		assertThat(idempotency.completed).isEmpty();
		verify(pushView, never()).send(anyString(), anyString(), anyString(), anyString());
	}

	@Test
	void rechazaNotificacionSinDestinatario() {
		EmailNotificationViewModel viewModel = new EmailNotificationViewModel(emailView, pushView, idempotency, validator);
		EventEnvelope<EmailNotification> event = envelope(
			"event-3",
			new EmailNotification("SHP-3", null, "Ana", "Estado", "Mensaje", null)
		);

		assertThatThrownBy(() -> viewModel.notifyRecipient(event))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("recipientEmail o deviceToken");
	}

	@Test
	void rechazaEnvelopeConPayloadInvalido() {
		EmailNotificationViewModel viewModel = new EmailNotificationViewModel(emailView, pushView, idempotency, validator);
		EventEnvelope<EmailNotification> event = envelope(
			"event-4",
			new EmailNotification("", "cliente@example.com", "Ana", "", "Mensaje", null)
		);

		assertThatThrownBy(() -> viewModel.notifyRecipient(event))
			.isInstanceOf(ConstraintViolationException.class);

		verify(emailView, never()).send(any());
	}

	@Test
	void generaUnPdfRealParaElTicketDeBodega() {
		byte[] bytes = new PdfNotificationView().renderTicket(
			new WarehouseTicket("SHP-5", "bodega@example.com", "Ana", "Calle 1", "Express", "Caja")
		);

		assertThat(bytes.length).isGreaterThan(100);
		assertThat(new String(bytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
	}

	@Test
	void adjuntaLaEtiquetaPdfAlCorreoDeBodega() {
		PdfNotificationView pdfView = new PdfNotificationView();
		WarehouseNotificationViewModel viewModel = new WarehouseNotificationViewModel(pdfView, emailView, idempotency, validator);
		ShippingLabel label = new ShippingLabel("SHP-6", "bodega@example.com", "Ana", "Calle 1", "RX-123");

		viewModel.sendLabel(envelope("event-6", label));

		verify(emailView).sendAttachment(
			eq("bodega@example.com"),
			eq("Etiqueta de despacho - SHP-6"),
			anyString(),
			eq("etiqueta-SHP-6.pdf"),
			argThat(bytes -> bytes != null && bytes.length > 100)
		);
	}

	private <T> EventEnvelope<T> envelope(String id, T payload) {
		return new EventEnvelope<>(
			"notification.requested",
			id,
			Instant.parse("2026-09-10T12:00:00Z"),
			"trace-1",
			"correlation-1",
			payload
		);
	}

	private static class InMemoryIdempotencyStore implements IdempotencyStore {

		private final Set<String> events = new LinkedHashSet<>();
		final Set<String> completed = new LinkedHashSet<>();

		@Override
		public ClaimResult claim(String eventId) {
			return events.add(eventId) ? ClaimResult.ACQUIRED : ClaimResult.DUPLICATE;
		}

		@Override
		public void complete(String eventId) {
			completed.add(eventId);
		}

		@Override
		public void release(String eventId) {
			events.remove(eventId);
		}
	}
}
