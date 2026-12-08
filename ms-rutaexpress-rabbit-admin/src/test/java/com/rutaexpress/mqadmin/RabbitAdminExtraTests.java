package com.rutaexpress.mqadmin;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.ShutdownSignalException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpIOException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Casos de P1-14 (validaciones y errores del broker), P1-12 (DLQ acumulado), P0-07 y P3-10. */
class RabbitAdminExtraTests {

    private final AmqpAdmin admin = mock(AmqpAdmin.class);
    private final RabbitTemplate template = mock(RabbitTemplate.class);
    private final ClienteGestion cliente = mock(ClienteGestion.class);
    private final MqAdminService monitor = mock(MqAdminService.class);
    private final RabbitTopology topologia = new RabbitTopology(new RabbitNombres());
    private final RabbitAdminService servicio = new RabbitAdminService(
            admin, template, cliente, topologia, monitor, "/", 86400000L, 604800000L, 10000
    );

    @Test
    void rechazaUnaColaConUnExchangeDeadLetterQueNoExiste() {
        when(cliente.existe(RutasGestion.exchange("/", "ex.fantasma"))).thenReturn(false);

        assertThatThrownBy(() ->
                servicio.crearCola(new CrearColaRequest("q.prueba", true, null, null, null, null, "ex.fantasma", null))
        )
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ex.fantasma")
                .hasMessageContaining("no existe");
        verify(admin, never()).declareQueue(any());
    }

    @Test
    void aceptaUnaColaCuyoExchangeDeadLetterExiste() {
        when(cliente.existe(RutasGestion.exchange("/", "ex.retencion.dlx"))).thenReturn(true);
        when(cliente.existe(RutasGestion.cola("/", "q.retencion"))).thenReturn(false);

        servicio.crearCola(
                new CrearColaRequest("q.retencion", true, 10000L, 5, null, "reject-publish", "ex.retencion.dlx", null)
        );

        verify(admin).declareQueue(any());
    }

    @Test
    void unaConfirmacionNegativaDelBrokerSeInformaComoConflictoYNoComoCaida() {
        when(cliente.existe(anyString())).thenReturn(true);
        doAnswer(invocacion -> {
            CorrelationData cd = invocacion.getArgument(3);
            cd.getFuture().complete(new CorrelationData.Confirm(false, null));
            return null;
        }).when(template).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));

        assertThatThrownBy(() ->
                servicio.publicarMensaje("ex.retencion", new PublicarMensajeRequest("retencion", "{}"))
        )
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("rechazado por la política de la cola");
    }

    @Test
    void reconciliarTraduceEl406DeUnaColaBaseConOtrosArgumentosAConflicto() {
        AMQP.Channel.Close cierre = new AMQP.Channel.Close.Builder()
                .replyCode(406)
                .replyText("PRECONDITION_FAILED")
                .classId(50)
                .methodId(10)
                .build();
        AmqpIOException causa = new AmqpIOException(new IOException(new ShutdownSignalException(true, false, cierre, null)));
        doThrow(causa).when(admin).declareQueue(any());

        assertThatThrownBy(servicio::reconciliar)
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("argumentos distintos");
    }

    @Test
    void eliminaUnExchangePropioYExigeForceParaUnoProtegido() {
        when(cliente.existe(anyString())).thenReturn(true);

        servicio.eliminarExchange("ex.demo", false);
        verify(admin).deleteExchange("ex.demo");

        assertThatThrownBy(() -> servicio.eliminarExchange("ex.rutaexpress.cmd", false))
                .isInstanceOf(ConflictoException.class);
        verify(admin, times(1)).deleteExchange(anyString());
    }

    @Test
    void creaUnEnlaceConLaRoutingKeyDelTopicIntacta() {
        when(cliente.existe(anyString())).thenReturn(true);
        when(cliente.lista(anyString())).thenReturn(List.of());

        servicio.crearEnlace(new CrearBindingRequest("ex.demo", "q.demo", null, "demo.#"));

        ArgumentCaptor<Binding> enlace = ArgumentCaptor.forClass(Binding.class);
        verify(admin).declareBinding(enlace.capture());
        assertThat(enlace.getValue().getRoutingKey()).isEqualTo("demo.#");
        assertThat(enlace.getValue().getExchange()).isEqualTo("ex.demo");
    }

    @Test
    void lasRutasDeGestionCodificanElVhostRaizYLosComodines() {
        assertThat(RutasGestion.cola("/", "q.demo")).isEqualTo("/api/queues/%2F/q.demo");
        assertThat(RutasGestion.politicasDelVhost("/")).isEqualTo("/api/policies/%2F");
    }

    @Test
    void lasPoliticasVigentesSeResumenConNombrePatronYDefinicion() {
        when(cliente.lista(RutasGestion.politicasDelVhost("/"))).thenReturn(
                List.of(
                        Map.of(
                                "name", "rutaexpress.trabajo",
                                "pattern", "^(q.a)$",
                                "apply-to", "queues",
                                "priority", 10,
                                "definition", Map.of("max-length", 10000)
                        )
                )
        );

        List<Map<String, Object>> politicas = servicio.politicas();

        assertThat(politicas).hasSize(1);
        assertThat(politicas.get(0).get("name")).isEqualTo("rutaexpress.trabajo");
        assertThat(politicas.get(0).get("applyTo")).isEqualTo("queues");
    }

    @Test
    void elResumenDelClusterMuestraNombreEjecucionMemoriaYAlarmas() {
        ClienteGestion nodos = mock(ClienteGestion.class);
        when(nodos.obtener(eq("/api/nodes"), eq(List.class))).thenReturn(
                List.of(
                        Map.of(
                                "name", "rabbit@rabbit1",
                                "running", true,
                                "mem_used", 100,
                                "mem_limit", 400,
                                "mem_alarm", false,
                                "disk_free_alarm", true,
                                "uptime", 5000,
                                "otro", "x"
                        )
                )
        );
        MqAdminService servicioMonitor = new MqAdminService(nodos, topologia, new SimpleMeterRegistry(), "/", 1);

        List<Map<String, Object>> resumen = servicioMonitor.cluster();

        assertThat(resumen).hasSize(1);
        assertThat(resumen.get(0).get("running")).isEqualTo(true);
        assertThat(resumen.get(0).get("diskFreeAlarm")).isEqualTo(true);
        assertThat(resumen.get(0)).doesNotContainKey("otro");
    }

    @Test
    void elAcumuladoDeLaDlqSigueSubiendoAunqueLaDlqEsteVacia() {
        ClienteGestion gestion = mock(ClienteGestion.class);
        when(gestion.lista(RutasGestion.colasDelVhost("/"))).thenReturn(
                List.of(
                        Map.of(
                                "name", "q.rutaexpress.notification.dlq",
                                "messages", 0,
                                "message_stats", Map.of("ack", 7, "ack_details", Map.of("rate", 0.5))
                        ),
                        Map.of("name", "q.rutaexpress.command", "messages", 3, "consumers", 1)
                )
        );
        MqAdminService servicioMonitor = new MqAdminService(gestion, topologia, new SimpleMeterRegistry(), "/", 1);

        Map<String, Object> metricas = servicioMonitor.metricas();

        assertThat(metricas.get("dlqMessages")).isEqualTo(0L);
        assertThat(metricas.get("dlqArrivedTotal")).isEqualTo(7L);
        assertThat(metricas.get("dlqArrivedRate")).isEqualTo(0.5);
    }

    @Test
    void laTopologiaInicialSeAplicaTrasReintentarMientrasRabbitMqNoResponde() {
        RabbitAdminService servicioAdmin = mock(RabbitAdminService.class);
        AtomicInteger llamadas = new AtomicInteger(0);
        when(servicioAdmin.reconciliar()).thenAnswer(inv -> {
            if (llamadas.incrementAndGet() < 3) {
                throw new BrokerNoDisponibleException("RabbitMQ aún no responde");
            }
            return Map.of();
        });

        new TopologiaInicial(servicioAdmin, true, 5, 0).aplicarConReintentos();

        verify(servicioAdmin, times(3)).reconciliar();
    }

    @Test
    void elListadoIncluyeLasColasCreadasDesdeLaApiYDejaFueraLasInternasAmq() {
        ClienteGestion gestion = mock(ClienteGestion.class);
        when(gestion.lista(RutasGestion.colasDelVhost("/"))).thenReturn(
                List.of(Map.of("name", "q.v2.prueba"), Map.of("name", "amq.gen-XYZ"))
        );
        doReturn(Map.of("messages", 2, "consumers", 0)).when(gestion).objeto(RutasGestion.cola("/", "q.v2.prueba"));
        MqAdminService servicioMonitor = new MqAdminService(gestion, topologia, new SimpleMeterRegistry(), "/", 1);

        Map<Object, Map<String, Object>> colas = servicioMonitor.colas().stream()
                .collect(Collectors.toMap(c -> c.get("name"), c -> c));

        assertThat(colas.get("q.v2.prueba").get("declared")).isEqualTo(true);
        assertThat(colas.get("q.v2.prueba").get("messages")).isEqualTo(2L);
        assertThat(colas).doesNotContainKey("amq.gen-XYZ");
    }
}
