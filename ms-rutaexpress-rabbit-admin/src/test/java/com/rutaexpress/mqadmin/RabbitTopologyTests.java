package com.rutaexpress.mqadmin;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;

import static org.assertj.core.api.Assertions.assertThat;

class RabbitTopologyTests {

    private final RabbitTopology topologia = new RabbitTopology(new RabbitNombres());

    @Test
    void declaraTresColasFuncionalesCadaUnaConSuDlq() {
        List<String> colas = topologia.declaraciones().stream()
                .filter(Queue.class::isInstance)
                .map(Queue.class::cast)
                .map(Queue::getName)
                .toList();
        assertThat(colas).containsExactlyInAnyOrder(
                "q.rutaexpress.command", "q.rutaexpress.command.dlq",
                "q.rutaexpress.notification", "q.rutaexpress.notification.dlq",
                "q.rutaexpress.audit", "q.rutaexpress.audit.dlq"
        );
    }

    @Test
    void usaDirectParaComandosYTopicParaEventos() {
        List<Declarable> declaraciones = topologia.declaraciones();
        assertThat(declaraciones.stream().filter(DirectExchange.class::isInstance)
                .map(DirectExchange.class::cast).map(DirectExchange::getName).toList())
                .containsExactlyInAnyOrder("ex.rutaexpress.cmd", "ex.rutaexpress.dlx");
        assertThat(declaraciones.stream().filter(TopicExchange.class::isInstance)
                .map(TopicExchange.class::cast).map(TopicExchange::getName).toList())
                .containsExactly("ex.rutaexpress.events");

        List<Binding> enlaces = declaraciones.stream()
                .filter(Binding.class::isInstance)
                .map(Binding.class::cast)
                .toList();
        assertThat(enlaces.stream()
                .filter(b -> "q.rutaexpress.command".equals(b.getDestination()) && "ex.rutaexpress.cmd".equals(b.getExchange()))
                .map(Binding::getRoutingKey)
                .toList())
                .containsExactlyInAnyOrder("capacity.reserve", "capacity.release");
        assertThat(enlaces).anyMatch(b -> "q.rutaexpress.audit".equals(b.getDestination())
                && "ex.rutaexpress.events".equals(b.getExchange())
                && "catalog.#".equals(b.getRoutingKey()));
        assertThat(enlaces).anyMatch(b -> "q.rutaexpress.notification".equals(b.getDestination())
                && "ex.rutaexpress.events".equals(b.getExchange())
                && "notification.#".equals(b.getRoutingKey()));
    }

    @Test
    void cadaColaDeadLetterHaciaElDlxYSuDlqQuedaEnlazadaConLaMismaClave() {
        List<Declarable> declaraciones = topologia.declaraciones();
        Queue principal = declaraciones.stream()
                .filter(Queue.class::isInstance)
                .map(Queue.class::cast)
                .filter(q -> "q.rutaexpress.notification".equals(q.getName()))
                .findFirst()
                .orElseThrow();
        assertThat(principal.getArguments())
                .containsEntry("x-dead-letter-exchange", "ex.rutaexpress.dlx")
                .containsEntry("x-dead-letter-routing-key", "notification");
        assertThat(declaraciones.stream().filter(Binding.class::isInstance).map(Binding.class::cast))
                .anyMatch(b -> "q.rutaexpress.notification.dlq".equals(b.getDestination())
                        && "ex.rutaexpress.dlx".equals(b.getExchange())
                        && "notification".equals(b.getRoutingKey()));
    }

    @Test
    void losNombresProtegidosIncluyenColasDlqYExchangesDelNucleo() {
        assertThat(topologia.nombresColasProtegidas()).hasSize(6);
        assertThat(topologia.nombresExchangesProtegidos())
                .containsExactlyInAnyOrder("ex.rutaexpress.cmd", "ex.rutaexpress.events", "ex.rutaexpress.dlx");
        assertThat(topologia.esEnlaceNucleo("ex.rutaexpress.cmd", "q.rutaexpress.command")).isTrue();
        assertThat(topologia.esEnlaceNucleo("ex.propio", "q.propia")).isFalse();
    }
}
