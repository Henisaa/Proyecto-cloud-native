package com.rutaexpress.report.dominio;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "TB_REPORT_SHIPMENTS")
public class SnapshotEnvio {

    @Id
    @Column(name = "shipment_id", nullable = false, length = 100)
    private String shipmentId;

    @Column(name = "service_type", nullable = false, length = 50)
    private String serviceType;

    @Column(name = "current_status", nullable = false, length = 50)
    private String currentStatus;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "delivered_at")
    private OffsetDateTime deliveredAt;

    @Column(name = "lead_time_minutes", precision = 10, scale = 2)
    private BigDecimal leadTimeMinutes;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

    @Column(name = "last_event_id", length = 100)
    private String lastEventId;

    public SnapshotEnvio() {
    }

    public SnapshotEnvio(
            String shipmentId,
            String serviceType,
            String currentStatus,
            OffsetDateTime createdAt,
            OffsetDateTime deliveredAt,
            BigDecimal leadTimeMinutes,
            OffsetDateTime updatedAt,
            String lastEventId
    ) {
        this.shipmentId = shipmentId;
        this.serviceType = serviceType;
        this.currentStatus = currentStatus;
        this.createdAt = createdAt;
        this.deliveredAt = deliveredAt;
        this.leadTimeMinutes = leadTimeMinutes;
        this.updatedAt = updatedAt != null ? updatedAt : OffsetDateTime.now();
        this.lastEventId = lastEventId;
    }

    public String getShipmentId() {
        return shipmentId;
    }

    public void setShipmentId(String shipmentId) {
        this.shipmentId = shipmentId;
    }

    public String getServiceType() {
        return serviceType;
    }

    public void setServiceType(String serviceType) {
        this.serviceType = serviceType;
    }

    public String getCurrentStatus() {
        return currentStatus;
    }

    public void setCurrentStatus(String currentStatus) {
        this.currentStatus = currentStatus;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getDeliveredAt() {
        return deliveredAt;
    }

    public void setDeliveredAt(OffsetDateTime deliveredAt) {
        this.deliveredAt = deliveredAt;
    }

    public BigDecimal getLeadTimeMinutes() {
        return leadTimeMinutes;
    }

    public void setLeadTimeMinutes(BigDecimal leadTimeMinutes) {
        this.leadTimeMinutes = leadTimeMinutes;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getLastEventId() {
        return lastEventId;
    }

    public void setLastEventId(String lastEventId) {
        this.lastEventId = lastEventId;
    }
}
