package com.rutaexpress.shipments.configuracion;

import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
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
 * Topología que usa shipments: exchange de comandos (direct), exchange de eventos (topic), dead-letter exchange,
 * la cola de auditoría con su DLQ y la plantilla de publicación con confirmaciones y mensajes persistentes.
 * Todos los nombres provienen de RabbitNombres (application.yml).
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
    public Queue colaAuditoria() {
        return QueueBuilder.durable(nombres.getQueues().getAudit().getName())
                .deadLetterExchange(nombres.getExchanges().getDeadLetter())
                .deadLetterRoutingKey(nombres.getQueues().getAudit().getDeadLetterKey())
                .build();
    }

    @Bean
    public Queue colaAuditoriaDlq() {
        return QueueBuilder.durable(nombres.getQueues().getAudit().getDlq()).build();
    }

    @Bean
    public Declarables enlacesAuditoria(Queue colaAuditoria, TopicExchange exchangeEventos) {
        List<Declarable> bindings = nombres.getQueues().getAudit().getBindings().stream()
                .<Declarable>map(patron -> BindingBuilder.bind(colaAuditoria).to(exchangeEventos).with(patron))
                .toList();
        return new Declarables(bindings);
    }

    @Bean
    public Binding enlaceAuditoriaDlq(Queue colaAuditoriaDlq, DirectExchange exchangeDeadLetter) {
        return BindingBuilder.bind(colaAuditoriaDlq)
                .to(exchangeDeadLetter)
                .with(nombres.getQueues().getAudit().getDeadLetterKey());
    }

    /**
     * Publicación JSON persistente y obligatoria (mandatory). El receptor infiere el tipo de su propio DTO,
     * por eso se eliminan las cabeceras __TypeId__ que añade el conversor.
     */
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

    /** ACK manual: el consumidor confirma cada mensaje tras procesarlo, o lo rechaza sin reencolar. */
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
