package com.rutaexpress.catalog.config;

import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * Declaración de la parte de la topología que usa catalog: el exchange de comandos (direct),
 * el de eventos (topic), el dead-letter exchange, la cola de comandos con su DLQ, y la plantilla
 * de publicación con confirmaciones. Los nombres provienen de RabbitNombres (application.yml).
 */
@Configuration
@EnableConfigurationProperties(RabbitNombres.class)
@ConditionalOnProperty(name = "app.rabbit.enabled", havingValue = "true", matchIfMissing = true)
public class RabbitMqConfig {

    private final RabbitNombres nombres;

    public RabbitMqConfig(RabbitNombres nombres) {
        this.nombres = nombres;
    }

    @Bean
    public DirectExchange exchangeComandos() {
        return new DirectExchange(nombres.getExchanges().getCommand(), true, false);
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
    public Queue colaComandos() {
        return QueueBuilder.durable(nombres.getQueues().getCommand().getName())
            .deadLetterExchange(nombres.getExchanges().getDeadLetter())
            .deadLetterRoutingKey(nombres.getQueues().getCommand().getDeadLetterKey())
            .build();
    }

    @Bean
    public Queue colaComandosDlq() {
        return QueueBuilder.durable(nombres.getQueues().getCommand().getDlq()).build();
    }

    @Bean
    public Declarables enlacesComandos(Queue colaComandos, DirectExchange exchangeComandos) {
        List<Binding> bindings = nombres.getQueues().getCommand().getBindings().stream()
            .map(clave -> BindingBuilder.bind(colaComandos).to(exchangeComandos).with(clave))
            .toList();
        return new Declarables(bindings);
    }

    @Bean
    public Binding enlaceComandosDlq(Queue colaComandosDlq, DirectExchange exchangeDeadLetter) {
        return BindingBuilder.bind(colaComandosDlq)
            .to(exchangeDeadLetter)
            .with(nombres.getQueues().getCommand().getDeadLetterKey());
    }

    /** Publicación JSON persistente, obligatoria (mandatory) y con confirmación del broker. */
    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, JsonMapper mapper) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(new JacksonJsonMessageConverter(mapper));
        template.setMandatory(true);
        template.addBeforePublishPostProcessors(mensaje -> {
            mensaje.getMessageProperties().getHeaders().remove("__TypeId__");
            mensaje.getMessageProperties().getHeaders().remove("__ContentTypeId__");
            mensaje.getMessageProperties().getHeaders().remove("__KeyTypeId__");
            mensaje.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            return mensaje;
        });
        return template;
    }

    /** ACK manual: el consumidor confirma o rechaza cada comando de forma explícita. */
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
