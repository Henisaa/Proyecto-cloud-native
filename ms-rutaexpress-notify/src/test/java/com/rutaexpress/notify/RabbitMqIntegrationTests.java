package com.rutaexpress.notify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rutaexpress.notify.config.RabbitNombres;
import com.rutaexpress.notify.model.ClaimResult;
import com.rutaexpress.notify.model.IdempotencyStore;
import com.rutaexpress.notify.viewmodel.EmailNotificationViewModel;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Pruebas contra un RabbitMQ real (Testcontainers). Se activan con RUN_DOCKER_TESTS=true.
 * La DLQ listener se desactiva aquí para que el mensaje fallido permanezca en la DLQ y pueda inspeccionarse.
 */
@Testcontainers
@SpringBootTest(
	properties = {
		"rutaexpress.security.enabled=false",
		"rutaexpress.notify.retry.max-attempts=2",
		"rutaexpress.notify.retry.initial-interval=0",
		"app.rabbit.dlq.auto-startup=false",
		"management.health.rabbit.enabled=false",
		"management.health.redis.enabled=false",
		"management.health.mail.enabled=false",
	}
)
@EnabledIfEnvironmentVariable(named = "RUN_DOCKER_TESTS", matches = "true")
class RabbitMqIntegrationTests {

	@Container
	static final RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:4.4-management");

	@DynamicPropertySource
	static void brokerProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.rabbitmq.host", rabbit::getHost);
		registry.add("spring.rabbitmq.port", rabbit::getAmqpPort);
		registry.add("spring.rabbitmq.username", rabbit::getAdminUsername);
		registry.add("spring.rabbitmq.password", rabbit::getAdminPassword);
	}

	@Autowired
	private RabbitTemplate template;

	@Autowired
	private RabbitAdmin admin;

	@Autowired
	private RabbitNombres nombres;

	@MockitoBean
	private EmailNotificationViewModel emailViewModel;

	@MockitoBean
	private IdempotencyStore idempotencyStore;

	@Test
	void declaraLaColaSuDlqYLosEnlacesEnElBroker() {
		assertThat(admin.getQueueInfo(nombres.getQueues().getNotification().getName())).isNotNull();
		assertThat(admin.getQueueInfo(nombres.getQueues().getNotification().getDlq())).isNotNull();
		assertThat(sourceBindings(nombres.getExchanges().getEvents())).contains("notification.#");
		assertThat(sourceBindings(nombres.getExchanges().getDeadLetter()))
			.contains(nombres.getQueues().getNotification().getDeadLetterKey());
	}

	@Test
	void unCorreoQueFallaSiempreTerminaEnLaDlqTrasLosReintentos() {
		when(idempotencyStore.claim(anyString())).thenReturn(ClaimResult.ACQUIRED);
		doThrow(new IllegalStateException("SMTP caído")).when(emailViewModel).notifyRecipient(any());

		publicar(
			"notification.email.send",
			"""
			{"type":"notification.requested","eventId":"evt-dlq","timestamp":"2026-09-10T12:00:00Z",
			 "traceId":"t","correlationId":"c",
			 "payload":{"shipmentId":"RX-9","recipientEmail":"cliente@example.com","recipientName":"Ana",
			            "subject":"Envío en ruta","message":"Mensaje"}}
			"""
		);

		await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
			assertThat(template.receive(nombres.getQueues().getNotification().getDlq(), 1_000)).isNotNull()
		);
	}

	@Test
	void unJsonInvalidoLlegaALaDlqSinReintentar() {
		publicar("notification.email.send", "{esto no es json");

		await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
			assertThat(template.receive(nombres.getQueues().getNotification().getDlq(), 1_000)).isNotNull()
		);
		verify(emailViewModel, never()).notifyRecipient(any());
	}

	private void publicar(String clave, String cuerpo) {
		Message mensaje = MessageBuilder.withBody(cuerpo.getBytes(StandardCharsets.UTF_8))
			.setContentType("application/json")
			.setMessageId("msg-" + System.nanoTime())
			.build();
		template.send(nombres.getExchanges().getEvents(), clave, mensaje);
	}

	private List<String> sourceBindings(String exchange) {
		List<Map<String, Object>> response = RestClient.create()
			.get()
			.uri(URI.create(rabbit.getHttpUrl() + "/api/exchanges/%2F/" + exchange + "/bindings/source"))
			.headers(headers -> headers.setBasicAuth(rabbit.getAdminUsername(), rabbit.getAdminPassword()))
			.retrieve()
			.body(new ParameterizedTypeReference<>() {});
		if (response == null) {
			return List.of();
		}
		return response.stream()
			.map(entry -> entry.get("routing_key"))
			.filter(String.class::isInstance)
			.map(String.class::cast)
			.filter(Objects::nonNull)
			.toList();
	}
}
