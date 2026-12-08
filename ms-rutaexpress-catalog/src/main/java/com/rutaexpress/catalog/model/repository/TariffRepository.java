package com.rutaexpress.catalog.model.repository;

import com.rutaexpress.catalog.model.entity.Tariff;
import com.rutaexpress.catalog.model.enums.ZoneType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TariffRepository extends JpaRepository<Tariff, Long> {

    List<Tariff> findByServiceId(Long serviceId);

    Optional<Tariff> findByServiceIdAndOriginZoneAndDestinationZone(
        Long serviceId,
        ZoneType originZone,
        ZoneType destinationZone
    );
}
