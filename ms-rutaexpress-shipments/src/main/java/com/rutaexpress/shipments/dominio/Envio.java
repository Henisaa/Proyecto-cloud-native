package com.rutaexpress.shipments.dominio;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.DynamicUpdate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * DynamicUpdate: cada escritura solo actualiza las columnas que cambió. Así, el resultado de capacidad que
 * llega por RabbitMQ y una transición de estado hecha en paralelo no se pisan entre sí.
 */
@Entity
@DynamicUpdate
@Table(name = "tb_shipments")
public class Envio {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id = UUID.randomUUID().toString();

    @Column(name = "tracking_code", length = 30, nullable = false, unique = true)
    private String trackingCode = "";

    @Column(name = "service_id", nullable = false)
    private long serviceId = 0L;

    /** Mismo largo que catalog_services.code (V5__ampliar_service_code.sql). */
    @Column(name = "service_code", length = 50)
    private String serviceCode;

    @Column(name = "service_type", length = 30)
    private String serviceType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    private EstadoEnvio status = EstadoEnvio.CREADO;

    @Column(name = "zone", length = 30)
    private String zone;

    @Column(name = "vehicle_type", length = 30)
    private String vehicleType;

    @Column(name = "recipient_name", length = 120, nullable = false)
    private String recipientName = "";

    @Column(name = "recipient_email", length = 120)
    private String recipientEmail;

    @Column(name = "recipient_phone", length = 30)
    private String recipientPhone;

    @Column(name = "origin_address", length = 250, nullable = false)
    private String originAddress = "";

    @Column(name = "destination_address", length = 250, nullable = false)
    private String destinationAddress = "";

    @Column(name = "weight_kg", precision = 10, scale = 2, nullable = false)
    private BigDecimal weightKg = BigDecimal.ZERO;

    @Column(name = "volume_m3", precision = 10, scale = 3, nullable = false)
    private BigDecimal volumeM3 = BigDecimal.ZERO;

    @Column(name = "packages_count", nullable = false)
    private int packagesCount = 1;

    @Column(name = "price", precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "customer_email", length = 120)
    private String customerEmail;

    @Column(name = "capacity_reserved", nullable = false)
    private boolean capacityReserved = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "capacity_status", length = 20, nullable = false)
    private EstadoCapacidad capacityStatus = EstadoCapacidad.NO_APLICA;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    /** commandId de la última reserva pedida: los resultados de comandos anteriores se descartan. */
    @Column(name = "last_reserve_command_id", length = 36)
    private String lastReserveCommandId;

    /** oid del usuario de Entra ID que creó el envío (identificador estable; el correo puede cambiar). */
    @Column(name = "owner_oid", length = 64)
    private String ownerOid;

    /** Bloqueo optimista: dos escrituras simultáneas sobre el mismo envío no se pisan (la segunda recibe 409). */
    @Version
    @Column(name = "version", nullable = false)
    private long version = 0L;

    public Envio() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTrackingCode() {
        return trackingCode;
    }

    public void setTrackingCode(String trackingCode) {
        this.trackingCode = trackingCode;
    }

    public long getServiceId() {
        return serviceId;
    }

    public void setServiceId(long serviceId) {
        this.serviceId = serviceId;
    }

    public String getServiceCode() {
        return serviceCode;
    }

    public void setServiceCode(String serviceCode) {
        this.serviceCode = serviceCode;
    }

    public String getServiceType() {
        return serviceType;
    }

    public void setServiceType(String serviceType) {
        this.serviceType = serviceType;
    }

    public EstadoEnvio getStatus() {
        return status;
    }

    public void setStatus(EstadoEnvio status) {
        this.status = status;
    }

    public String getZone() {
        return zone;
    }

    public void setZone(String zone) {
        this.zone = zone;
    }

    public String getVehicleType() {
        return vehicleType;
    }

    public void setVehicleType(String vehicleType) {
        this.vehicleType = vehicleType;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public void setRecipientName(String recipientName) {
        this.recipientName = recipientName;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }

    public void setRecipientEmail(String recipientEmail) {
        this.recipientEmail = recipientEmail;
    }

    public String getRecipientPhone() {
        return recipientPhone;
    }

    public void setRecipientPhone(String recipientPhone) {
        this.recipientPhone = recipientPhone;
    }

    public String getOriginAddress() {
        return originAddress;
    }

    public void setOriginAddress(String originAddress) {
        this.originAddress = originAddress;
    }

    public String getDestinationAddress() {
        return destinationAddress;
    }

    public void setDestinationAddress(String destinationAddress) {
        this.destinationAddress = destinationAddress;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public void setWeightKg(BigDecimal weightKg) {
        this.weightKg = weightKg;
    }

    public BigDecimal getVolumeM3() {
        return volumeM3;
    }

    public void setVolumeM3(BigDecimal volumeM3) {
        this.volumeM3 = volumeM3;
    }

    public int getPackagesCount() {
        return packagesCount;
    }

    public void setPackagesCount(int packagesCount) {
        this.packagesCount = packagesCount;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public void setCustomerEmail(String customerEmail) {
        this.customerEmail = customerEmail;
    }

    public boolean isCapacityReserved() {
        return capacityReserved;
    }

    public void setCapacityReserved(boolean capacityReserved) {
        this.capacityReserved = capacityReserved;
    }

    public EstadoCapacidad getCapacityStatus() {
        return capacityStatus;
    }

    public void setCapacityStatus(EstadoCapacidad capacityStatus) {
        this.capacityStatus = capacityStatus;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getLastReserveCommandId() {
        return lastReserveCommandId;
    }

    public void setLastReserveCommandId(String lastReserveCommandId) {
        this.lastReserveCommandId = lastReserveCommandId;
    }

    public String getOwnerOid() {
        return ownerOid;
    }

    public void setOwnerOid(String ownerOid) {
        this.ownerOid = ownerOid;
    }

    public long getVersion() {
        return version;
    }

    public void setVersion(long version) {
        this.version = version;
    }
}
