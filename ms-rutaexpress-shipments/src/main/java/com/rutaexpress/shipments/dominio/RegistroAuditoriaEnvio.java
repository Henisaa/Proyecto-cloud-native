package com.rutaexpress.shipments.dominio;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Traza de auditoría local de los eventos que shipments consume de la cola de auditoría.
 * eventId es la clave: un mismo evento entregado dos veces se registra una sola vez.
 */
@Entity
@Table(name = "tb_auditoria_envio")
public class RegistroAuditoriaEnvio {

    @Id
    @Column(name = "event_id", length = 100, nullable = false)
    private String eventId = "";

    @Column(name = "shipment_id", length = 36, nullable = false)
    private String shipmentId = "";

    @Column(name = "event_type", length = 80, nullable = false)
    private String tipoEvento = "";

    @Column(name = "routing_key", length = 120, nullable = false)
    private String routingKey = "";

    @Column(name = "detail", length = 250)
    private String detalle;

    @Column(name = "occurred_at", nullable = false)
    private Instant ocurridoEn = Instant.now();

    @Column(name = "received_at", nullable = false)
    private Instant recibidoEn = Instant.now();

    public RegistroAuditoriaEnvio() {
    }

    public RegistroAuditoriaEnvio(
            String eventId,
            String shipmentId,
            String tipoEvento,
            String routingKey,
            String detalle,
            Instant ocurridoEn,
            Instant recibidoEn
    ) {
        this.eventId = eventId;
        this.shipmentId = shipmentId;
        this.tipoEvento = tipoEvento;
        this.routingKey = routingKey;
        this.detalle = detalle;
        this.ocurridoEn = ocurridoEn;
        this.recibidoEn = recibidoEn;
    }

    public String getEventId() {
        return eventId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }

    public String getShipmentId() {
        return shipmentId;
    }

    public void setShipmentId(String shipmentId) {
        this.shipmentId = shipmentId;
    }

    public String getTipoEvento() {
        return tipoEvento;
    }

    public void setTipoEvento(String tipoEvento) {
        this.tipoEvento = tipoEvento;
    }

    public String getRoutingKey() {
        return routingKey;
    }

    public void setRoutingKey(String routingKey) {
        this.routingKey = routingKey;
    }

    public String getDetalle() {
        return detalle;
    }

    public void setDetalle(String detalle) {
        this.detalle = detalle;
    }

    public Instant getOcurridoEn() {
        return ocurridoEn;
    }

    public void setOcurridoEn(Instant ocurridoEn) {
        this.ocurridoEn = ocurridoEn;
    }

    public Instant getRecibidoEn() {
        return recibidoEn;
    }

    public void setRecibidoEn(Instant recibidoEn) {
        this.recibidoEn = recibidoEn;
    }
}
