package com.rutaexpress.catalog.model.entity;

import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.ServiceStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(
    name = "catalog_services",
    indexes = {
        @Index(name = "idx_services_code", columnList = "code", unique = true),
        @Index(name = "idx_services_status", columnList = "status"),
        @Index(name = "idx_services_category", columnList = "category")
    }
)
public class CatalogService {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ServiceCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ServiceStatus status = ServiceStatus.ACTIVE;

    @Column(name = "estimated_delivery_hours", nullable = false)
    private int estimatedDeliveryHours = 24;

    @Column(name = "base_price", nullable = false)
    private double basePrice = 0.0;

    @Column(name = "price_per_km", nullable = false)
    private double pricePerKm = 0.0;

    @Column(name = "price_per_kg", nullable = false)
    private double pricePerKg = 0.0;

    @Column(nullable = false)
    private boolean active = true;

    @OneToMany(mappedBy = "service", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private Set<FleetCapacity> capacities = new HashSet<>();

    @OneToMany(mappedBy = "service", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @BatchSize(size = 50)
    private Set<Tariff> tariffs = new HashSet<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public CatalogService() {
    }

    public CatalogService(
        String code,
        String name,
        String description,
        ServiceCategory category,
        ServiceStatus status,
        int estimatedDeliveryHours,
        double basePrice,
        double pricePerKm,
        double pricePerKg,
        boolean active
    ) {
        this.code = code;
        this.name = name;
        this.description = description;
        this.category = category;
        this.status = status;
        this.estimatedDeliveryHours = estimatedDeliveryHours;
        this.basePrice = basePrice;
        this.pricePerKm = pricePerKm;
        this.pricePerKg = pricePerKg;
        this.active = active;
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public void addCapacity(FleetCapacity capacity) {
        this.capacities.add(capacity);
        capacity.setService(this);
    }

    public void addTariff(Tariff tariff) {
        this.tariffs.add(tariff);
        tariff.setService(this);
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public ServiceCategory getCategory() {
        return category;
    }

    public void setCategory(ServiceCategory category) {
        this.category = category;
    }

    public ServiceStatus getStatus() {
        return status;
    }

    public void setStatus(ServiceStatus status) {
        this.status = status;
    }

    public int getEstimatedDeliveryHours() {
        return estimatedDeliveryHours;
    }

    public void setEstimatedDeliveryHours(int estimatedDeliveryHours) {
        this.estimatedDeliveryHours = estimatedDeliveryHours;
    }

    public double getBasePrice() {
        return basePrice;
    }

    public void setBasePrice(double basePrice) {
        this.basePrice = basePrice;
    }

    public double getPricePerKm() {
        return pricePerKm;
    }

    public void setPricePerKm(double pricePerKm) {
        this.pricePerKm = pricePerKm;
    }

    public double getPricePerKg() {
        return pricePerKg;
    }

    public void setPricePerKg(double pricePerKg) {
        this.pricePerKg = pricePerKg;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Set<FleetCapacity> getCapacities() {
        return capacities;
    }

    public void setCapacities(Set<FleetCapacity> capacities) {
        this.capacities = capacities;
    }

    public Set<Tariff> getTariffs() {
        return tariffs;
    }

    public void setTariffs(Set<Tariff> tariffs) {
        this.tariffs = tariffs;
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
