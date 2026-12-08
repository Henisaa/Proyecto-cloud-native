package com.rutaexpress.catalog.model.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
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

import java.time.LocalDateTime;

@Entity
@Table(
    name = "tariffs",
    indexes = {
        @Index(name = "idx_tariff_service", columnList = "service_id"),
        @Index(name = "idx_tariff_zones", columnList = "origin_zone, destination_zone")
    }
)
public class Tariff {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id", nullable = false)
    private CatalogService service;

    @Enumerated(EnumType.STRING)
    @Column(name = "origin_zone", nullable = false, length = 30)
    private ZoneType originZone;

    @Enumerated(EnumType.STRING)
    @Column(name = "destination_zone", nullable = false, length = 30)
    private ZoneType destinationZone;

    @Column(name = "base_fare", nullable = false)
    private double baseFare;

    @Column(name = "per_km_rate", nullable = false)
    private double perKmRate;

    @Column(name = "per_kg_rate", nullable = false)
    private double perKgRate;

    @Column(name = "min_fare", nullable = false)
    private double minFare;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public Tariff() {
    }

    public Tariff(
        CatalogService service,
        ZoneType originZone,
        ZoneType destinationZone,
        double baseFare,
        double perKmRate,
        double perKgRate,
        double minFare,
        boolean active
    ) {
        this.service = service;
        this.originZone = originZone;
        this.destinationZone = destinationZone;
        this.baseFare = baseFare;
        this.perKmRate = perKmRate;
        this.perKgRate = perKgRate;
        this.minFare = minFare;
        this.active = active;
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public double calculateEstimate(double distanceKm, double weightKg) {
        double total = baseFare + (distanceKm * perKmRate) + (weightKg * perKgRate);
        return Math.max(total, minFare);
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

    public ZoneType getOriginZone() {
        return originZone;
    }

    public void setOriginZone(ZoneType originZone) {
        this.originZone = originZone;
    }

    public ZoneType getDestinationZone() {
        return destinationZone;
    }

    public void setDestinationZone(ZoneType destinationZone) {
        this.destinationZone = destinationZone;
    }

    public double getBaseFare() {
        return baseFare;
    }

    public void setBaseFare(double baseFare) {
        this.baseFare = baseFare;
    }

    public double getPerKmRate() {
        return perKmRate;
    }

    public void setPerKmRate(double perKmRate) {
        this.perKmRate = perKmRate;
    }

    public double getPerKgRate() {
        return perKgRate;
    }

    public void setPerKgRate(double perKgRate) {
        this.perKgRate = perKgRate;
    }

    public double getMinFare() {
        return minFare;
    }

    public void setMinFare(double minFare) {
        this.minFare = minFare;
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
}
