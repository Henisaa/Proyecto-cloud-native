package com.rutaexpress.mqadmin;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Topología fija del clúster: tres exchanges, tres colas funcionales y una DLQ por cola.
 *  - exchange de comandos (direct): comandos punto a punto; la cola de capacidad la consume catalog.
 *  - exchange de eventos (topic): eventos y solicitudes de notificación enrutadas por patrones.
 *  - dead-letter exchange (direct): recibe los rechazos de cada cola y los entrega a su DLQ.
 */
@Configuration
@EnableConfigurationProperties(RabbitNombres.class)
public class RabbitTopology {

    private final RabbitNombres nombres;
    private final DirectExchange comandos;
    private final TopicExchange eventos;
    private final DirectExchange deadLetter;

    public RabbitTopology(RabbitNombres nombres) {
        this.nombres = nombres;
        this.comandos = new DirectExchange(nombres.getExchanges().getCommand(), true, false);
        this.eventos = new TopicExchange(nombres.getExchanges().getEvents(), true, false);
        this.deadLetter = new DirectExchange(nombres.getExchanges().getDeadLetter(), true, false);
    }

    @Bean
    public DirectExchange exchangeComandos() {
        return comandos;
    }

    @Bean
    public TopicExchange exchangeEventos() {
        return eventos;
    }

    @Bean
    public DirectExchange exchangeDeadLetter() {
        return deadLetter;
    }

    @Bean
    public Declarables declaracionesNucleo() {
        return new Declarables(declaraciones());
    }

    /** Declaraciones idempotentes de la topología fija; RabbitAdmin las aplica al conectar y en POST /topology. */
    public List<Declarable> declaraciones() {
        List<Declarable> lista = new ArrayList<>();
        lista.add(comandos);
        lista.add(eventos);
        lista.add(deadLetter);
        for (RabbitNombres.Cola cola : nombres.getQueues().todas()) {
            Exchange origen = cola.getName().equals(nombres.getQueues().getCommand().getName()) ? comandos : eventos;
            Queue principal = QueueBuilder.durable(cola.getName())
                    .deadLetterExchange(deadLetter.getName())
                    .deadLetterRoutingKey(cola.getDeadLetterKey())
                    .build();
            Queue dlq = QueueBuilder.durable(cola.getDlq()).build();
            lista.add(principal);
            lista.add(dlq);
            for (String clave : cola.getBindings()) {
                lista.add(BindingBuilder.bind(principal).to(origen).with(clave).noargs());
            }
            lista.add(BindingBuilder.bind(dlq).to(deadLetter).with(cola.getDeadLetterKey()));
        }
        return lista;
    }

    public Set<String> nombresExchangesProtegidos() {
        return Set.of(
                nombres.getExchanges().getCommand(),
                nombres.getExchanges().getEvents(),
                nombres.getExchanges().getDeadLetter()
        );
    }

    public Set<String> nombresColasProtegidas() {
        return nombres.getQueues().todas().stream()
                .flatMap(cola -> Stream.of(cola.getName(), cola.getDlq()))
                .collect(Collectors.toSet());
    }

    public List<String> colasDeMonitoreo() {
        return nombresColasProtegidas().stream().sorted().toList();
    }

    public List<String> colasDeTrabajo() {
        return nombres.getQueues().todas().stream().map(RabbitNombres.Cola::getName).toList();
    }

    public List<String> dlqs() {
        return nombres.getQueues().todas().stream().map(RabbitNombres.Cola::getDlq).toList();
    }

    /** Un enlace es parte del núcleo si une un exchange fijo con una cola fija. */
    public boolean esEnlaceNucleo(String origen, String destino) {
        return nombresExchangesProtegidos().contains(origen) && nombresColasProtegidas().contains(destino);
    }
}
