package com.rutaexpress.catalog.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;

/**
 * Reserva de capacidad de un envío. shipment_id es la clave primaria: un envío no puede tener dos reservas
 * ni liberar dos veces, y la liberación siempre actúa sobre la línea (capacityId) que se reservó.
 */
@Entity
@Table(name = "tb_capacity_reservations")
public class ReservaCapacidad implements Persistable<String> {

    @Id
    @Column(name = "shipment_id", length = 36, nullable = false)
    private String shipmentId = "";

    @Column(name = "capacity_id", nullable = false)
    private long capacityId = 0;

    @Column(name = "packages", nullable = false)
    private int paquetes = 0;

    @Column(name = "vehicle_type", length = 30)
    private String vehicleType;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", length = 20, nullable = false)
    private EstadoReserva estado = EstadoReserva.ACTIVA;

    @Column(name = "reserve_command_id", length = 64, nullable = false)
    private String reservaCommandId = "";

    @Column(name = "release_command_id", length = 64)
    private String liberacionCommandId;

    @Column(name = "created_at", nullable = false)
    private Instant creadaEn = Instant.now();

    @Column(name = "released_at")
    private Instant liberadaEn;

    // La clave UUID viene del envío, no la genera JPA. Un registro nuevo debe usar INSERT;
    // merge podría actualizar la reserva que ganó otra transacción y descontar dos veces.
    @Transient
    private boolean nueva = true;

    public ReservaCapacidad() {
    }

    public ReservaCapacidad(String shipmentId) {
        this.shipmentId = shipmentId;
    }

    public ReservaCapacidad(
        String shipmentId,
        long capacityId,
        int paquetes,
        String vehicleType,
        EstadoReserva estado,
        String reservaCommandId
    ) {
        this.shipmentId = shipmentId;
        this.capacityId = capacityId;
        this.paquetes = paquetes;
        this.vehicleType = vehicleType;
        this.estado = estado;
        this.reservaCommandId = reservaCommandId;
    }

    public ReservaCapacidad(
        String shipmentId,
        long capacityId,
        int paquetes,
        String vehicleType,
        EstadoReserva estado,
        String reservaCommandId,
        String liberacionCommandId
    ) {
        this(shipmentId, capacityId, paquetes, vehicleType, estado, reservaCommandId);
        this.liberacionCommandId = liberacionCommandId;
    }

    @Override
    public String getId() {
        return shipmentId;
    }

    @Override
    public boolean isNew() {
        return nueva;
    }

    @PostLoad
    @PostPersist
    public void marcarPersistida() {
        this.nueva = false;
    }

    public String getShipmentId() {
        return shipmentId;
    }

    public void setShipmentId(String shipmentId) {
        this.shipmentId = shipmentId;
    }

    public long getCapacityId() {
        return capacityId;
    }

    public void setCapacityId(long capacityId) {
        this.capacityId = capacityId;
    }

    public int getPaquetes() {
        return paquetes;
    }

    public void setPaquetes(int paquetes) {
        this.paquetes = paquetes;
    }

    public String getVehicleType() {
        return vehicleType;
    }

    public void setVehicleType(String vehicleType) {
        this.vehicleType = vehicleType;
    }

    public EstadoReserva getEstado() {
        return estado;
    }

    public void setEstado(EstadoReserva estado) {
        this.estado = estado;
    }

    public String getReservaCommandId() {
        return reservaCommandId;
    }

    public void setReservaCommandId(String reservaCommandId) {
        this.reservaCommandId = reservaCommandId;
    }

    public String getLiberacionCommandId() {
        return liberacionCommandId;
    }

    public void setLiberacionCommandId(String liberacionCommandId) {
        this.liberacionCommandId = liberacionCommandId;
    }

    public Instant getCreadaEn() {
        return creadaEn;
    }

    public void setCreadaEn(Instant creadaEn) {
        this.creadaEn = creadaEn;
    }

    public Instant getLiberadaEn() {
        return liberadaEn;
    }

    public void setLiberadaEn(Instant liberadaEn) {
        this.liberadaEn = liberadaEn;
    }
}
