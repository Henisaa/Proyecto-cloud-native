package com.rutaexpress.notify.config;

import java.util.List;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Declaración de la parte de la topología que consume notify: el exchange de eventos (topic),
 * el dead-letter exchange, la cola de notificaciones con su DLQ y los enlaces. Sin nombres literales:
 * todo sale de RabbitNombres (application.properties).
 */
@Configuration
@EnableConfigurationProperties(RabbitNombres.class)
public class RabbitMqConfig {

	private final RabbitNombres nombres;

	public RabbitMqConfig(RabbitNombres nombres) {
		this.nombres = nombres;
	}

	@Bean
	public TopicExchange exchangeEventos() {
		return new TopicExchange(nombres.getExchanges().getEvents(), true, false);
	}

	@Bean
	public DirectExchange exchangeDeadLetter() {
		return new DirectExchange(nombres.getExchanges().getDeadLetter(), true, false);
	}

	@Bean
	public Queue colaNotificaciones() {
		return QueueBuilder.durable(nombres.getQueues().getNotification().getName())
			.deadLetterExchange(nombres.getExchanges().getDeadLetter())
			.deadLetterRoutingKey(nombres.getQueues().getNotification().getDeadLetterKey())
			.build();
	}

	@Bean
	public Queue colaNotificacionesDlq() {
		return QueueBuilder.durable(nombres.getQueues().getNotification().getDlq()).build();
	}

	@Bean
	public Declarables enlacesNotificaciones(Queue colaNotificaciones, TopicExchange exchangeEventos) {
		List<Declarable> bindings = nombres.getQueues().getNotification().getBindings().stream()
			.map(patron -> (Declarable) BindingBuilder.bind(colaNotificaciones).to(exchangeEventos).with(patron))
			.toList();
		return new Declarables(bindings);
	}

	@Bean
	public Binding enlaceNotificacionesDlq(Queue colaNotificacionesDlq, DirectExchange exchangeDeadLetter) {
		return BindingBuilder.bind(colaNotificacionesDlq)
			.to(exchangeDeadLetter)
			.with(nombres.getQueues().getNotification().getDeadLetterKey());
	}

	/** ACK manual: el consumidor confirma o rechaza cada mensaje de forma explícita. */
	@Bean
	public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(ConnectionFactory connectionFactory) {
		SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
		factory.setConnectionFactory(connectionFactory);
		factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
		factory.setPrefetchCount(nombres.getConsumer().getPrefetch());
		factory.setObservationEnabled(true);
		return factory;
	}
}
