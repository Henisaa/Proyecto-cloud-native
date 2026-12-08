package com.rutaexpress.catalog.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Registro de cada comando de capacidad procesado. Su clave (commandId) hace idempotente el consumo:
 * un comando duplicado devuelve el resultado guardado y no vuelve a modificar la capacidad.
 */
@Entity
@Table(name = "tb_capacity_commands")
public class RegistroComandoCapacidad {

    @Id
    @Column(name = "command_id", length = 64, nullable = false)
    private String commandId = "";

    @Column(name = "command_type", length = 20, nullable = false)
    private String tipo = "";

    @Column(name = "shipment_id", length = 36, nullable = false)
    private String shipmentId = "";

    @Column(name = "result", length = 20, nullable = false)
    private String resultado = "";

    @Column(name = "vehicle_type", length = 30)
    private String vehicleType;

    @Column(name = "remaining_capacity", nullable = false)
    private int capacidadRestante = 0;

    @Column(name = "detail", length = 250)
    private String detalle = "";

    @Column(name = "processed_at", nullable = false)
    private Instant procesadoEn = Instant.now();

    public RegistroComandoCapacidad() {
    }

    public RegistroComandoCapacidad(
        String commandId,
        String tipo,
        String shipmentId,
        String resultado,
        String vehicleType,
        int capacidadRestante,
        String detalle,
        Instant procesadoEn
    ) {
        this.commandId = commandId;
        this.tipo = tipo;
        this.shipmentId = shipmentId;
        this.resultado = resultado;
        this.vehicleType = vehicleType;
        this.capacidadRestante = capacidadRestante;
        this.detalle = detalle;
        this.procesadoEn = procesadoEn;
    }

    public RegistroComandoCapacidad(
        String commandId,
        String tipo,
        String shipmentId,
        String resultado,
        String vehicleType,
        int capacidadRestante,
        String detalle
    ) {
        this(commandId, tipo, shipmentId, resultado, vehicleType, capacidadRestante, detalle, Instant.now());
    }

    public String getCommandId() {
        return commandId;
    }

    public void setCommandId(String commandId) {
        this.commandId = commandId;
    }

    public String getTipo() {
        return tipo;
    }

    public void setTipo(String tipo) {
        this.tipo = tipo;
    }

    public String getShipmentId() {
        return shipmentId;
    }

    public void setShipmentId(String shipmentId) {
        this.shipmentId = shipmentId;
    }

    public String getResultado() {
        return resultado;
    }

    public void setResultado(String resultado) {
        this.resultado = resultado;
    }

    public String getVehicleType() {
        return vehicleType;
    }

    public void setVehicleType(String vehicleType) {
        this.vehicleType = vehicleType;
    }

    public int getCapacidadRestante() {
        return capacidadRestante;
    }

    public void setCapacidadRestante(int capacidadRestante) {
        this.capacidadRestante = capacidadRestante;
    }

    public String getDetalle() {
        return detalle;
    }

    public void setDetalle(String detalle) {
        this.detalle = detalle;
    }

    public Instant getProcesadoEn() {
        return procesadoEn;
    }

    public void setProcesadoEn(Instant procesadoEn) {
        this.procesadoEn = procesadoEn;
    }
}
