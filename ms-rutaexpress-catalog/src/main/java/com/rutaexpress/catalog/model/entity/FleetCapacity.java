package com.rutaexpress.catalog.model.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;

@Entity
@Table(
    name = "fleet_capacities",
    indexes = {
        @Index(name = "idx_capacity_service", columnList = "service_id"),
        @Index(name = "idx_capacity_zone", columnList = "zone"),
        @Index(name = "idx_capacity_vehicle", columnList = "vehicle_type")
    }
)
public class FleetCapacity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id", nullable = false)
    private CatalogService service;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ZoneType zone;

    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_type", nullable = false, length = 30)
    private VehicleType vehicleType;

    @Column(name = "max_daily_packages", nullable = false)
    private int maxDailyPackages;

    @Column(name = "current_booked_packages", nullable = false)
    private int currentBookedPackages = 0;

    @Column(name = "max_weight_kg", nullable = false)
    private double maxWeightKg;

    @Column(name = "max_volume_m3", nullable = false)
    private double maxVolumeM3;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    /** Bloqueo optimista: una edición administrativa concurrente con una reserva recibe un conflicto. */
    @Version
    @Column(name = "version", nullable = false)
    private long version = 0;

    public FleetCapacity() {
    }

    public FleetCapacity(
        CatalogService service,
        ZoneType zone,
        VehicleType vehicleType,
        int maxDailyPackages,
        int currentBookedPackages,
        double maxWeightKg,
        double maxVolumeM3,
        boolean active
    ) {
        this.service = service;
        this.zone = zone;
        this.vehicleType = vehicleType;
        this.maxDailyPackages = maxDailyPackages;
        this.currentBookedPackages = currentBookedPackages;
        this.maxWeightKg = maxWeightKg;
        this.maxVolumeM3 = maxVolumeM3;
        this.active = active;
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public int getAvailablePackages() {
        return Math.max(maxDailyPackages - currentBookedPackages, 0);
    }

    public boolean isFull() {
        return currentBookedPackages >= maxDailyPackages;
    }

    public double getUtilizationPercentage() {
        if (maxDailyPackages > 0) {
            return ((double) currentBookedPackages / (double) maxDailyPackages) * 100.0;
        }
        return 0.0;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public CatalogService getService() {
        return service;
    }

    public void setService(CatalogService service) {
        this.service = service;
    }

    public ZoneType getZone() {
        return zone;
    }

    public void setZone(ZoneType zone) {
        this.zone = zone;
    }

    public VehicleType getVehicleType() {
        return vehicleType;
    }

    public void setVehicleType(VehicleType vehicleType) {
        this.vehicleType = vehicleType;
    }

    public int getMaxDailyPackages() {
        return maxDailyPackages;
    }

    public void setMaxDailyPackages(int maxDailyPackages) {
        this.maxDailyPackages = maxDailyPackages;
    }

    public int getCurrentBookedPackages() {
        return currentBookedPackages;
    }

    public void setCurrentBookedPackages(int currentBookedPackages) {
        this.currentBookedPackages = currentBookedPackages;
    }

    public double getMaxWeightKg() {
        return maxWeightKg;
    }

    public void setMaxWeightKg(double maxWeightKg) {
        this.maxWeightKg = maxWeightKg;
    }

    public double getMaxVolumeM3() {
        return maxVolumeM3;
    }

    public void setMaxVolumeM3(double maxVolumeM3) {
        this.maxVolumeM3 = maxVolumeM3;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public long getVersion() {
        return version;
    }

    public void setVersion(long version) {
        this.version = version;
    }
}
