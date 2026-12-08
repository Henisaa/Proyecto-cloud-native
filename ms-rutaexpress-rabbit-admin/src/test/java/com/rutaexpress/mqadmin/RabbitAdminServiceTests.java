package com.rutaexpress.mqadmin;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RabbitAdminServiceTests {

    private final AmqpAdmin admin = mock(AmqpAdmin.class);
    private final RabbitTemplate template = mock(RabbitTemplate.class);
    private final ClienteGestion cliente = mock(ClienteGestion.class);
    private final MqAdminService monitor = mock(MqAdminService.class);
    private final RabbitTopology topologia = new RabbitTopology(new RabbitNombres());
    private final RabbitAdminService servicio = new RabbitAdminService(
            admin, template, cliente, topologia, monitor, "/", 86400000L, 604800000L, 10000
    );

    @Test
    void rechazaUnNombreDeColaVacioSinTocarElBroker() {
        assertThatThrownBy(() -> servicio.crearCola(new CrearColaRequest(" ", true, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nombre de la cola es obligatorio");
        verify(admin, never()).declareQueue(any());
    }

    @Test
    void rechazaElPrefijoReservadoAmqYLosCaracteresNoPermitidos() {
        assertThatThrownBy(() -> servicio.crearCola(new CrearColaRequest("amq.gen-1", true, null, null, null, null, null, null)))
                .hasMessageContaining("amq.");
        assertThatThrownBy(() -> servicio.crearCola(new CrearColaRequest("cola con espacios", true, null, null, null, null, null, null)))
                .hasMessageContaining("no es válido");
    }

    @Test
    void rechazaUnaRetencionFueraDeRangoConUnMensajeClaro() {
        assertThatThrownBy(() -> servicio.crearCola(new CrearColaRequest("q.prueba", true, 10L, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ttlMs debe estar entre");
    }

    @Test
    void creaLaColaConLosArgumentosDeRetencionYExpiracion() {
        when(cliente.existe(anyString())).thenReturn(false);

        servicio.crearCola(
                new CrearColaRequest("q.prueba", true, 60000L, 500, 3600000L, "drop-head", null, null)
        );

        ArgumentCaptor<Queue> captor = ArgumentCaptor.forClass(Queue.class);
        verify(admin).declareQueue(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("q.prueba");
        assertThat(captor.getValue().getArguments())
                .containsEntry("x-message-ttl", 60000L)
                .containsEntry("x-max-length", 500)
                .containsEntry("x-expires", 3600000L)
                .containsEntry("x-overflow", "drop-head");
    }

    @Test
    void respondeConflictoSiLaColaYaExiste() {
        when(cliente.existe(anyString())).thenReturn(true);

        assertThatThrownBy(() -> servicio.crearCola(new CrearColaRequest("q.prueba", true, null, null, null, null, null, null)))
                .isInstanceOf(ConflictoException.class);
        verify(admin, never()).declareQueue(any());
    }

    @Test
    void noEliminaLaTopologiaProtegidaSinForce() {
        when(cliente.existe(anyString())).thenReturn(true);

        assertThatThrownBy(() -> servicio.eliminarCola("q.rutaexpress.command", false))
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("force=true");
        verify(admin, never()).deleteQueue(anyString());
    }

    @Test
    void eliminaUnaColaPropiaQueExiste() {
        when(cliente.existe(anyString())).thenReturn(true);

        servicio.eliminarCola("q.prueba", false);

        verify(admin).deleteQueue("q.prueba");
    }

    @Test
    void responde404AlEliminarUnaColaInexistente() {
        when(cliente.existe(anyString())).thenReturn(false);

        assertThatThrownBy(() -> servicio.eliminarCola("q.fantasma", false))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    void validaElTipoDeExchange() {
        assertThatThrownBy(() -> servicio.crearExchange(new CrearExchangeRequest("ex.prueba", "rare", true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no es válido");
    }

    @Test
    void noCreaEnlacesSiElExchangeDeOrigenNoExiste() {
        when(cliente.existe(anyString())).thenReturn(false);

        assertThatThrownBy(() ->
                servicio.crearEnlace(new CrearBindingRequest("ex.fantasma", "q.prueba", null, "a.b"))
        ).isInstanceOf(RecursoNoEncontradoException.class);
        verify(admin, never()).declareBinding(any());
    }

    @Test
    void publicaUnMensajeConfirmadoPorElBroker() {
        when(cliente.existe(anyString())).thenReturn(true);
        doAnswer(invocacion -> {
            CorrelationData cd = invocacion.getArgument(3);
            cd.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(template).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));

        Map<String, Object> resultado = servicio.publicarMensaje(
                "ex.rutaexpress.cmd",
                new PublicarMensajeRequest("capacity.reserve", "{}")
        );

        assertThat(resultado.get("confirmed")).isEqualTo(true);
        assertThat(resultado.get("routed")).isEqualTo(true);
    }

    @Test
    void reconciliarDeclaraLaTopologiaFijaYAplicaLaRetencionPorDefecto() {
        servicio.reconciliar();

        verify(admin, times(3)).declareExchange(any());
        verify(admin, times(6)).declareQueue(any());
        verify(monitor).aplicarRetencion(new RetentionRequest(86400000L, 604800000L, 10000));
    }
}
