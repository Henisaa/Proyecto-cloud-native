package com.rutaexpress.catalog.model.repository;

import com.rutaexpress.catalog.model.entity.FleetCapacity;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FleetCapacityRepository extends JpaRepository<FleetCapacity, Long> {

    List<FleetCapacity> findByServiceId(Long serviceId);

    List<FleetCapacity> findByServiceIdAndZone(Long serviceId, ZoneType zone);

    Optional<FleetCapacity> findByServiceIdAndZoneAndVehicleType(
        Long serviceId,
        ZoneType zone,
        VehicleType vehicleType
    );

    /** Lectura con bloqueo de escritura: evita que dos reservas simultáneas vendan el mismo cupo. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<FleetCapacity> findLockedByServiceIdAndZoneAndVehicleType(
        Long serviceId,
        ZoneType zone,
        VehicleType vehicleType
    );

    /** Reserva y descuento ordenados por id y con bloqueo: sin interbloqueos entre comandos concurrentes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT c FROM FleetCapacity c
        WHERE c.service.id = :serviceId
          AND c.zone = :zone
          AND c.active = true
          AND c.currentBookedPackages < c.maxDailyPackages
          AND c.maxWeightKg >= :weightKg
          AND c.maxVolumeM3 >= :volumeM3
        ORDER BY c.id
    """)
    List<FleetCapacity> findLockedAvailable(
        @Param("serviceId") Long serviceId,
        @Param("zone") ZoneType zone,
        @Param("weightKg") double weightKg,
        @Param("volumeM3") double volumeM3
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM FleetCapacity c WHERE c.id = :id")
    Optional<FleetCapacity> findLockedById(@Param("id") Long id);

    @Query("""
        SELECT c FROM FleetCapacity c
        WHERE c.service.id = :serviceId
          AND c.zone = :zone
          AND c.active = true
          AND c.currentBookedPackages < c.maxDailyPackages
          AND c.maxWeightKg >= :weightKg
          AND c.maxVolumeM3 >= :volumeM3
    """)
    List<FleetCapacity> findAvailableCapacities(
        @Param("serviceId") Long serviceId,
        @Param("zone") ZoneType zone,
        @Param("weightKg") double weightKg,
        @Param("volumeM3") double volumeM3
    );
}
