package com.rutaexpress.shipments.mensajeria;

import com.rabbitmq.client.Channel;
import com.rutaexpress.shipments.configuracion.RabbitNombres;
import com.rutaexpress.shipments.dominio.Envio;
import com.rutaexpress.shipments.dominio.EstadoCapacidad;
import com.rutaexpress.shipments.dominio.EstadoEnvio;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MensajeriaTests {

    private static final String RESERVA_CAPACIDAD = """
            {"eventId":"cmd-9:resultado","payload":{"shipmentId":"s-1","result":"RESERVADA"}}""";

    private final RabbitNombres nombres = new RabbitNombres();
    private final JsonMapper mapper = JsonMapper.builder().findAndAddModules().build();

    @Test
    void publicaElEventoDeEstadoYEsperaLaConfirmacionDelBroker() {
        RabbitTemplate plantilla = mock(RabbitTemplate.class);
        confirmar(plantilla, true);

        publicador(plantilla).publicarEstado(envio(EstadoEnvio.ACEPTADO), "ana@rutaexpress.local");

        verify(plantilla).convertAndSend(
                eq("ex.rutaexpress.events"),
                eq("shipment.status.ACEPTADO"),
                any(Object.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class)
        );
    }

    @Test
    void siElBrokerNoConfirmaLaOperacionFallaParaQueLaTransaccionSeRevierta() {
        RabbitTemplate plantilla = mock(RabbitTemplate.class);
        confirmar(plantilla, false);

        assertThatThrownBy(() -> publicador(plantilla).publicarEstado(envio(EstadoEnvio.CREADO), "LOCAL"))
                .isInstanceOf(MensajeriaNoDisponibleException.class);
    }

    @Test
    void conRabbitMqDeshabilitadoNoIntentaPublicar() {
        RabbitTemplate plantilla = mock(RabbitTemplate.class);

        new MensajeriaPublicador(plantilla, false, "bodega@rutaexpress.local", nombres)
                .publicarEstado(envio(EstadoEnvio.CREADO), "LOCAL");

        verifyNoInteractions(plantilla);
    }

    @Test
    void laSolicitudDeReservaUsaElExchangeDeComandosYDevuelveElCommandId() {
        RabbitTemplate plantilla = mock(RabbitTemplate.class);
        confirmar(plantilla, true);

        String commandId = publicador(plantilla).solicitarReserva(envio(EstadoEnvio.ACEPTADO), "cmd-1");

        assertThat(commandId).isEqualTo("cmd-1");
        verify(plantilla).convertAndSend(
                eq("ex.rutaexpress.cmd"),
                eq("capacity.reserve"),
                any(Object.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class)
        );
    }

    @Test
    void unEventoDeAuditoriaSeRegistraYSeConfirmaConAck() throws Exception {
        AuditoriaEnvioService auditoria = mock(AuditoriaEnvioService.class);
        Channel canal = mock(Channel.class);
        String cuerpo = """
                {"eventId":"evt-1","type":"shipment.status.changed","payload":{"shipmentId":"s-1"}}""";

        listener(auditoria, publicador(mock(RabbitTemplate.class)), 1)
                .onEvento(mensaje(5, "shipment.status.ACEPTADO", cuerpo), canal);

        verify(auditoria).registrarEstado(eq(mapper.readTree(cuerpo)), eq("shipment.status.ACEPTADO"));
        verify(canal).basicAck(5, false);
    }

    @Test
    void unaRoutingKeyDesconocidaVaALaDlqSinReintentar() throws Exception {
        AuditoriaEnvioService auditoria = mock(AuditoriaEnvioService.class);
        Channel canal = mock(Channel.class);

        listener(auditoria, publicador(mock(RabbitTemplate.class)), 3)
                .onEvento(mensaje(6, "otra.cosa", """
                        {"eventId":"evt-2"}"""), canal);

        verify(canal).basicNack(6, false, false);
        verifyNoInteractions(auditoria);
    }

    @Test
    void unaReservaConfirmadaParaUnEnvioCanceladoDisparaLaLiberacionCompensatoria() throws Exception {
        AuditoriaEnvioService auditoria = mock(AuditoriaEnvioService.class);
        RabbitTemplate plantilla = mock(RabbitTemplate.class);
        confirmar(plantilla, true);
        Envio cancelado = envio(EstadoEnvio.CANCELADO);
        cancelado.setCapacityStatus(EstadoCapacidad.RESERVADA);
        when(auditoria.aplicarResultadoCapacidad(eq(mapper.readTree(RESERVA_CAPACIDAD)), eq("catalog.capacity.reserved")))
                .thenReturn(new ResultadoAplicado(AccionPosterior.COMPENSAR, cancelado, "cmd-9:resultado"));
        Channel canal = mock(Channel.class);

        listener(auditoria, publicador(plantilla), 1)
                .onEvento(mensaje(7, "catalog.capacity.reserved", RESERVA_CAPACIDAD), canal);

        verify(plantilla).convertAndSend(
                eq("ex.rutaexpress.cmd"),
                eq("capacity.release"),
                any(Object.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class)
        );
        verify(canal).basicAck(7, false);
    }

    @Test
    void unResultadoDeCapacidadSinCompensacionSoloSeConfirma() throws Exception {
        AuditoriaEnvioService auditoria = mock(AuditoriaEnvioService.class);
        RabbitTemplate plantilla = mock(RabbitTemplate.class);
        Channel canal = mock(Channel.class);
        when(auditoria.aplicarResultadoCapacidad(any(JsonNode.class), eq("catalog.capacity.rejected")))
                .thenReturn(new ResultadoAplicado(AccionPosterior.NINGUNA));

        listener(auditoria, publicador(plantilla), 1)
                .onEvento(mensaje(8, "catalog.capacity.rejected", """
                        {"eventId":"cmd-10:resultado","payload":{"shipmentId":"s-2","result":"RECHAZADA"}}"""), canal);

        verify(canal).basicAck(8, false);
        verify(plantilla, never()).convertAndSend(
                anyString(),
                anyString(),
                any(Object.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class)
        );
    }

    private MensajeriaPublicador publicador(RabbitTemplate plantilla) {
        return new MensajeriaPublicador(plantilla, true, "bodega@rutaexpress.local", nombres);
    }

    private AuditoriaListener listener(AuditoriaEnvioService auditoria, MensajeriaPublicador publicador, int intentos) {
        RabbitNombres copia = new RabbitNombres();
        copia.getConsumer().setMaxAttempts(intentos);
        copia.getConsumer().setInitialIntervalMs(0L);
        return new AuditoriaListener(auditoria, publicador, copia, mapper);
    }

    private void confirmar(RabbitTemplate plantilla, boolean ack) {
        doAnswer(invocacion -> {
            CorrelationData data = invocacion.getArgument(4);
            data.getFuture().complete(new CorrelationData.Confirm(ack, ack ? null : "rechazado"));
            return null;
        }).when(plantilla).convertAndSend(
                anyString(),
                anyString(),
                any(Object.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class)
        );
    }

    private Envio envio(EstadoEnvio estado) {
        Envio envio = new Envio();
        envio.setTrackingCode("RX-TEST1234");
        envio.setServiceId(1L);
        envio.setZone("URBAN_CENTER");
        envio.setRecipientName("Ana");
        envio.setRecipientEmail("ana@example.com");
        envio.setOriginAddress("Origen 1");
        envio.setDestinationAddress("Destino 2");
        envio.setPackagesCount(2);
        envio.setStatus(estado);
        return envio;
    }

    private Message mensaje(long etiqueta, String clave, String cuerpo) {
        MessageProperties props = new MessageProperties();
        props.setDeliveryTag(etiqueta);
        props.setReceivedRoutingKey(clave);
        props.setMessageId("msg-" + etiqueta);
        return new Message(cuerpo.getBytes(StandardCharsets.UTF_8), props);
    }
}
