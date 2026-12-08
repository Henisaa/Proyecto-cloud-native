package com.rutaexpress.notify;

import static org.assertj.core.api.Assertions.assertThat;

import com.rutaexpress.notify.config.RabbitMqConfig;
import com.rutaexpress.notify.config.RabbitNombres;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;

class RabbitMqConfigTests {

	private final RabbitMqConfig config = new RabbitMqConfig(new RabbitNombres());

	@Test
	void laColaDeNotificacionesEnviaSusRechazosAlDeadLetterExchangeConSuClave() {
		Queue cola = config.colaNotificaciones();

		assertThat(cola.getName()).isEqualTo("q.rutaexpress.notification");
		assertThat(cola.getArguments())
			.containsEntry("x-dead-letter-exchange", "ex.rutaexpress.dlx")
			.containsEntry("x-dead-letter-routing-key", "notification");
	}

	@Test
	void laDlqQuedaEnlazadaAlDeadLetterExchangeConLaMismaClave() {
		Queue dlq = config.colaNotificacionesDlq();
		Binding enlace = config.enlaceNotificacionesDlq(dlq, config.exchangeDeadLetter());

		assertThat(dlq.getName()).isEqualTo("q.rutaexpress.notification.dlq");
		assertThat(enlace.getDestination()).isEqualTo("q.rutaexpress.notification.dlq");
		assertThat(enlace.getExchange()).isEqualTo("ex.rutaexpress.dlx");
		assertThat(enlace.getRoutingKey()).isEqualTo("notification");
	}

	@Test
	void enlazaLaColaAlExchangeDeEventosConElPatronNotification() {
		List<Binding> enlaces = config.enlacesNotificaciones(config.colaNotificaciones(), config.exchangeEventos())
			.getDeclarables().stream()
			.filter(Binding.class::isInstance)
			.map(Binding.class::cast)
			.toList();

		assertThat(enlaces).extracting(Binding::getExchange).containsOnly("ex.rutaexpress.events");
		assertThat(enlaces).extracting(Binding::getRoutingKey).containsExactly("notification.#");
	}
}
