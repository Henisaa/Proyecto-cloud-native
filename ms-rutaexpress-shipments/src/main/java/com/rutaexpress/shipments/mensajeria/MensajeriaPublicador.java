package com.rutaexpress.shipments.mensajeria;

import com.rutaexpress.shipments.comandos.ComandoEnvelope;
import com.rutaexpress.shipments.comandos.EmailNotification;
import com.rutaexpress.shipments.comandos.ShippingLabel;
import com.rutaexpress.shipments.comandos.WarehouseTicket;
import com.rutaexpress.shipments.configuracion.RabbitNombres;
import com.rutaexpress.shipments.dominio.Envio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Productor de shipments. Cada publicación espera la confirmación del broker (publisher confirms).
 * Se llama dentro de la transacción de la operación: si el broker no confirma, MensajeriaNoDisponibleException
 * revierte el cambio de estado. Así un envío nunca queda cambiado sin que su comando o evento haya llegado.
 *
 *  - Comandos (direct, ex.<caso>.cmd): capacity.reserve / capacity.release hacia catalog.
 *  - Eventos (topic, ex.<caso>.events): shipment.status.<ESTADO> hacia la auditoría.
 *  - Solicitudes de notificación (topic): notification.* hacia notify.
 */
@Component
public class MensajeriaPublicador {

    private static final Logger logger = LoggerFactory.getLogger(MensajeriaPublicador.class);

    private final RabbitTemplate rabbitTemplate;
    private final boolean habilitado;
    private final String warehouseEmail;
    private final RabbitNombres nombres;
    private final long esperaConfirmacionMs;

    public MensajeriaPublicador(
            RabbitTemplate rabbitTemplate,
            boolean habilitado,
            String warehouseEmail,
            RabbitNombres nombres
    ) {
        this(rabbitTemplate, habilitado, warehouseEmail, nombres, 3000L);
    }

    @Autowired
    public MensajeriaPublicador(
            @Autowired(required = false) RabbitTemplate rabbitTemplate,
            @Value("${app.rabbit.enabled:true}") boolean habilitado,
            @Value("${app.notify.warehouse-email:bodega@rutaexpress.local}") String warehouseEmail,
            RabbitNombres nombres,
            @Value("${app.rabbit.confirm-timeout-ms:3000}") long esperaConfirmacionMs
    ) {
        this.rabbitTemplate = rabbitTemplate;
        this.habilitado = habilitado;
        this.warehouseEmail = warehouseEmail;
        this.nombres = nombres;
        this.esperaConfirmacionMs = esperaConfirmacionMs;
    }

    public void publicarEstado(Envio envio, String actor) {
        String clave = nombres.getRouting().getShipmentStatusPrefix() + envio.getStatus().name();
        publicar(nombres.getExchanges().getEvents(), clave, envolver("shipment.status.changed", envio.getId(), new EventoEstadoPayload(
                envio.getId(),
                envio.getTrackingCode(),
                envio.getStatus().name(),
                envio.getServiceId(),
                envio.getServiceCode(),
                envio.getVehicleType(),
                envio.getZone(),
                envio.getPackagesCount(),
                envio.getWeightKg(),
                actor
        )));
    }

    /** commandId: el que quedó guardado en el envío (lastReserveCommandId), para descartar resultados viejos. */
    public String solicitarReserva(Envio envio, String commandId) {
        publicarComando(nombres.getRouting().getCapacityReserve(), envolver("capacity.reserve.requested", commandId, comandoCapacidad(envio)));
        return commandId;
    }

    /** commandId determinista (IdsComando): reenviar la liberación nunca descuenta dos veces. */
    public String solicitarLiberacion(Envio envio, String commandId) {
        publicarComando(nombres.getRouting().getCapacityRelease(), envolver("capacity.release.requested", commandId, comandoCapacidad(envio)));
        return commandId;
    }

    public void enviarEmailEstado(Envio envio, String subject, String mensaje) {
        enviarEmailEstado(envio, subject, mensaje, UUID.randomUUID().toString());
    }

    public void enviarEmailEstado(Envio envio, String subject, String mensaje, String eventId) {
        if (envio.getRecipientEmail() == null || envio.getRecipientEmail().isBlank()) {
            logger.info("Envío {} sin correo de destinatario; no se solicita email", envio.getId());
            return;
        }
        publicar(nombres.getExchanges().getEvents(), nombres.getRouting().getNotificationEmail(), envolver("notification.requested", eventId,
                new EmailNotification(
                        envio.getId(),
                        envio.getRecipientEmail(),
                        envio.getRecipientName(),
                        subject,
                        mensaje
                )));
    }

    public void generarTicketBodega(Envio envio) {
        publicar(nombres.getExchanges().getEvents(), nombres.getRouting().getNotificationTicket(), envolver("warehouse.ticket.requested", UUID.randomUUID().toString(),
                new WarehouseTicket(
                        envio.getId(),
                        warehouseEmail,
                        envio.getRecipientName(),
                        envio.getDestinationAddress(),
                        envio.getServiceCode() != null ? envio.getServiceCode() : "SERVICIO",
                        envio.getPackagesCount() + " paquete(s) - " + envio.getWeightKg() + " kg - " + envio.getVolumeM3() + " m3"
                )));
    }

    public void generarEtiqueta(Envio envio) {
        publicar(nombres.getExchanges().getEvents(), nombres.getRouting().getNotificationLabel(), envolver("label.requested", UUID.randomUUID().toString(),
                new ShippingLabel(
                        envio.getId(),
                        warehouseEmail,
                        envio.getRecipientName(),
                        envio.getDestinationAddress(),
                        envio.getTrackingCode()
                )));
    }

    private ComandoCapacidadPayload comandoCapacidad(Envio envio) {
        return new ComandoCapacidadPayload(
                envio.getId(),
                envio.getServiceId(),
                envio.getZone() != null ? envio.getZone() : "URBAN_CENTER",
                envio.getVehicleType(),
                envio.getPackagesCount(),
                envio.getWeightKg().doubleValue(),
                envio.getVolumeM3().doubleValue()
        );
    }

    private void publicarComando(String clave, ComandoEnvelope<?> sobre) {
        publicar(nombres.getExchanges().getCommand(), clave, sobre);
    }

    private <T> ComandoEnvelope<T> envolver(String tipo, String eventId, T payload) {
        return new ComandoEnvelope<>(
                tipo,
                eventId,
                Instant.now(),
                UUID.randomUUID().toString(),
                eventId,
                payload
        );
    }

    private void publicar(String exchange, String clave, ComandoEnvelope<?> sobre) {
        if (!habilitado || rabbitTemplate == null) {
            logger.debug("RabbitMQ deshabilitado; se omite {} ({})", sobre.type(), clave);
            return;
        }
        MessagePostProcessor identificar = mensaje -> {
            mensaje.getMessageProperties().setMessageId(sobre.eventId());
            return mensaje;
        };
        CorrelationData correlacion = new CorrelationData(sobre.eventId());
        try {
            rabbitTemplate.convertAndSend(exchange, clave, sobre, identificar, correlacion);
            CorrelationData.Confirm confirmacion = correlacion.getFuture().get(esperaConfirmacionMs, TimeUnit.MILLISECONDS);
            if (confirmacion == null || !confirmacion.isAck() || correlacion.getReturned() != null) {
                boolean ack = confirmacion != null && confirmacion.isAck();
                throw new IllegalStateException(
                        "el broker no confirmó el mensaje (ack=" + ack + ", sinRuta=" + (correlacion.getReturned() != null) + ")"
                );
            }
            logger.info("Mensaje {} publicado en {} con routing key {}", sobre.type(), exchange, clave);
        } catch (Exception ex) {
            logger.warn("Error publicando {} en {}: {}", clave, exchange, ex.getMessage());
            throw new MensajeriaNoDisponibleException("No se pudo confirmar " + sobre.type() + " en RabbitMQ; la operación se revierte", ex);
        }
    }
}
