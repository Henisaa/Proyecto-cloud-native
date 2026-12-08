package com.rutaexpress.notify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rutaexpress.notify.config.NotificationProperties;
import com.rutaexpress.notify.model.ClaimResult;
import com.rutaexpress.notify.model.EmailNotification;
import com.rutaexpress.notify.model.EventEnvelope;
import com.rutaexpress.notify.model.IdempotencyStore;
import com.rutaexpress.notify.model.RedisIdempotencyStore;
import com.rutaexpress.notify.view.EmailNotificationView;
import com.rutaexpress.notify.view.PushNotificationView;
import com.rutaexpress.notify.viewmodel.EmailNotificationViewModel;
import com.rutaexpress.notify.viewmodel.EventoEnProcesoException;
import jakarta.validation.Validation;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** P1-11: una marca "processing" previa no se toma como duplicado, así la notificación no se pierde. */
class IdempotenciaEnProcesoTests {

	private StringRedisTemplate redis;
	private ValueOperations<String, String> operaciones;
	private RedisIdempotencyStore tienda;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		redis = mock(StringRedisTemplate.class);
		operaciones = mock(ValueOperations.class);
		tienda = new RedisIdempotencyStore(redis, new NotificationProperties());
		when(redis.opsForValue()).thenReturn(operaciones);
	}

	@Test
	void unaClaveLibreSeTomaParaProcesar() {
		when(operaciones.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);

		assertThat(tienda.claim("evt-1")).isEqualTo(ClaimResult.ACQUIRED);
	}

	@Test
	void unaClaveCompletadaEsUnDuplicadoReal() {
		when(operaciones.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);
		when(operaciones.get(anyString())).thenReturn("completed");

		assertThat(tienda.claim("evt-2")).isEqualTo(ClaimResult.DUPLICATE);
	}

	@Test
	void unaClaveEnProcesoNoEsUnDuplicado() {
		when(operaciones.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);
		when(operaciones.get(anyString())).thenReturn("processing");

		assertThat(tienda.claim("evt-3")).isEqualTo(ClaimResult.IN_PROGRESS);
	}

	@Test
	void conElEventoEnProcesoElProcesadorFallaParaReintentarYNoEnviaNada() {
		EmailNotificationView emailView = mock(EmailNotificationView.class);
		PushNotificationView pushView = mock(PushNotificationView.class);
		IdempotencyStore tiendaEnProceso = new IdempotencyStore() {
			@Override
			public ClaimResult claim(String eventId) {
				return ClaimResult.IN_PROGRESS;
			}

			@Override
			public void complete(String eventId) {
			}

			@Override
			public void release(String eventId) {
			}
		};
		EmailNotificationViewModel viewModel = new EmailNotificationViewModel(
			emailView,
			pushView,
			tiendaEnProceso,
			Validation.buildDefaultValidatorFactory().getValidator()
		);
		EmailNotification notificacion = new EmailNotification(
			"SHP-9", "cliente@example.com", "Ana", "Asunto", "Mensaje", null
		);
		EventEnvelope<EmailNotification> evento = new EventEnvelope<>(
			"notification.requested",
			"evt-9",
			Instant.parse("2026-10-20T10:00:00Z"),
			"t",
			"c",
			notificacion
		);

		assertThatThrownBy(() -> viewModel.notifyRecipient(evento))
			.isInstanceOf(EventoEnProcesoException.class);

		verify(emailView, never()).send(any());
	}
}
