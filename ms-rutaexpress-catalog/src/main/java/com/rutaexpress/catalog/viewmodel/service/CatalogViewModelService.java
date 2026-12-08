package com.rutaexpress.catalog.viewmodel.service;

import com.rutaexpress.catalog.event.CatalogEventPublisher;
import com.rutaexpress.catalog.model.entity.CatalogService;
import com.rutaexpress.catalog.model.entity.FleetCapacity;
import com.rutaexpress.catalog.model.entity.Tariff;
import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.ServiceStatus;
import com.rutaexpress.catalog.model.repository.CatalogServiceRepository;
import com.rutaexpress.catalog.model.repository.FleetCapacityRepository;
import com.rutaexpress.catalog.model.repository.TariffRepository;
import com.rutaexpress.catalog.viewmodel.request.CapacityCheckRequestViewModel;
import com.rutaexpress.catalog.viewmodel.request.CapacityReleaseViewModel;
import com.rutaexpress.catalog.viewmodel.request.CapacityReservationViewModel;
import com.rutaexpress.catalog.viewmodel.request.CreateCapacityViewModel;
import com.rutaexpress.catalog.viewmodel.request.CreateServiceViewModel;
import com.rutaexpress.catalog.viewmodel.request.CreateTariffViewModel;
import com.rutaexpress.catalog.viewmodel.request.UpdateCapacityViewModel;
import com.rutaexpress.catalog.viewmodel.request.UpdateServiceViewModel;
import com.rutaexpress.catalog.viewmodel.request.UpdateStatusViewModel;
import com.rutaexpress.catalog.viewmodel.request.UpdateTariffViewModel;
import com.rutaexpress.catalog.viewmodel.response.CapacityCheckResultViewModel;
import com.rutaexpress.catalog.viewmodel.response.CapacityDetailViewModel;
import com.rutaexpress.catalog.viewmodel.response.CapacityReservationResultViewModel;
import com.rutaexpress.catalog.viewmodel.response.ServiceDetailViewModel;
import com.rutaexpress.catalog.viewmodel.response.ServiceSummaryViewModel;
import com.rutaexpress.catalog.viewmodel.response.TariffDetailViewModel;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Objects;

@Service
@Transactional
public class CatalogViewModelService {

    private final CatalogServiceRepository serviceRepository;
    private final FleetCapacityRepository capacityRepository;
    private final TariffRepository tariffRepository;
    private final CatalogEventPublisher eventPublisher;

    public CatalogViewModelService(
        CatalogServiceRepository serviceRepository,
        FleetCapacityRepository capacityRepository,
        TariffRepository tariffRepository,
        CatalogEventPublisher eventPublisher
    ) {
        this.serviceRepository = serviceRepository;
        this.capacityRepository = capacityRepository;
        this.tariffRepository = tariffRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "catalog_services", key = "'list_' + #category + '_' + #status + '_' + #active")
    public List<ServiceSummaryViewModel> getAllServices(
        ServiceCategory category,
        ServiceStatus status,
        Boolean active
    ) {
        List<CatalogService> services = serviceRepository.searchServices(category, status, active);
        return services.stream().map(this::toSummaryViewModel).toList();
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "catalog_service_details", key = "#id")
    public ServiceDetailViewModel getServiceById(long id) {
        CatalogService service = serviceRepository.findByIdWithDetails(id)
            .orElseThrow(() -> new NoSuchElementException("Catalog service not found with ID: " + id));
        return toDetailViewModel(service);
    }

    @Transactional(readOnly = true)
    public ServiceDetailViewModel getServiceByCode(String code) {
        CatalogService service = serviceRepository.findByCode(code)
            .orElseThrow(() -> new NoSuchElementException("Catalog service not found with code: " + code));
        return toDetailViewModel(service);
    }

    @CacheEvict(value = {"catalog_services", "catalog_service_details"}, allEntries = true)
    public ServiceDetailViewModel createService(CreateServiceViewModel request) {
        String normalizedCode = request.code().trim().toUpperCase(Locale.ROOT);
        if (serviceRepository.existsByCode(normalizedCode)) {
            throw new IllegalArgumentException("A service with code '" + request.code() + "' already exists");
        }

        CatalogService newService = new CatalogService(
            normalizedCode,
            request.name().trim(),
            request.description() != null ? request.description().trim() : null,
            request.category(),
            ServiceStatus.ACTIVE,
            request.estimatedDeliveryHours(),
            request.basePrice(),
            request.pricePerKm(),
            request.pricePerKg(),
            true
        );

        CatalogService saved = serviceRepository.save(newService);

        // Publish Kafka event
        eventPublisher.publishServiceCreated(
            Objects.requireNonNull(saved.getId()),
            saved.getCode(),
            saved.getName(),
            saved.getCategory().name(),
            saved.getBasePrice(),
            saved.getEstimatedDeliveryHours()
        );

        return toDetailViewModel(saved);
    }

    @CacheEvict(value = {"catalog_services", "catalog_service_details"}, allEntries = true)
    public ServiceDetailViewModel updateService(long id, UpdateServiceViewModel request) {
        CatalogService service = serviceRepository.findByIdWithDetails(id)
            .orElseThrow(() -> new NoSuchElementException("Catalog service not found with ID: " + id));

        if (request.name() != null) {
            service.setName(request.name().trim());
        }
        if (request.description() != null) {
            service.setDescription(request.description().trim());
        }
        if (request.category() != null) {
            service.setCategory(request.category());
        }
        if (request.estimatedDeliveryHours() != null) {
            service.setEstimatedDeliveryHours(request.estimatedDeliveryHours());
        }
        if (request.basePrice() != null) {
            service.setBasePrice(request.basePrice());
        }
        if (request.pricePerKm() != null) {
            service.setPricePerKm(request.pricePerKm());
        }
        if (request.pricePerKg() != null) {
            service.setPricePerKg(request.pricePerKg());
        }
        if (request.status() != null) {
            service.setStatus(request.status());
        }
        if (request.active() != null) {
            service.setActive(request.active());
        }

        CatalogService updated = serviceRepository.save(service);

        eventPublisher.publishServiceUpdated(
            Objects.requireNonNull(updated.getId()),
            updated.getCode(),
            updated.getStatus().name(),
            updated.isActive()
        );

        return toDetailViewModel(updated);
    }

    @CacheEvict(value = {"catalog_services", "catalog_service_details"}, allEntries = true)
    public ServiceDetailViewModel updateServiceStatus(long id, UpdateStatusViewModel request) {
        CatalogService service = serviceRepository.findByIdWithDetails(id)
            .orElseThrow(() -> new NoSuchElementException("Catalog service not found with ID: " + id));

        service.setStatus(request.status());
        if (request.active() != null) {
            service.setActive(request.active());
        }

        CatalogService updated = serviceRepository.save(service);

        eventPublisher.publishServiceUpdated(
            Objects.requireNonNull(updated.getId()),
            updated.getCode(),
            updated.getStatus().name(),
            updated.isActive()
        );

        return toDetailViewModel(updated);
    }

    @CacheEvict(value = {"catalog_services", "catalog_service_details"}, allEntries = true)
    public void deleteService(long id) {
        CatalogService service = serviceRepository.findById(id)
            .orElseThrow(() -> new NoSuchElementException("Catalog service not found with ID: " + id));

        service.setActive(false);
        service.setStatus(ServiceStatus.INACTIVE);
        serviceRepository.save(service);

        eventPublisher.publishServiceUpdated(
            Objects.requireNonNull(service.getId()),
            service.getCode(),
            ServiceStatus.INACTIVE.name(),
            false
        );
    }

    // --- Capacity Management ---

    @Transactional(readOnly = true)
    public List<CapacityDetailViewModel> getCapacities(long serviceId) {
        return capacityRepository.findByServiceId(serviceId)
            .stream()
            .map(this::toCapacityViewModel)
            .toList();
    }

    @CacheEvict(value = "catalog_service_details", key = "#serviceId")
    public CapacityDetailViewModel addCapacity(long serviceId, CreateCapacityViewModel request) {
        CatalogService service = serviceRepository.findById(serviceId)
            .orElseThrow(() -> new NoSuchElementException("Catalog service not found with ID: " + serviceId));

        if (capacityRepository.findByServiceIdAndZoneAndVehicleType(serviceId, request.zone(), request.vehicleType()).isPresent()) {
            throw new IllegalArgumentException(
                "Capacity for vehicle type '" + request.vehicleType() + "' in zone '" + request.zone() + "' already exists"
            );
        }

        FleetCapacity capacity = new FleetCapacity(
            service,
            request.zone(),
            request.vehicleType(),
            request.maxDailyPackages(),
            0,
            request.maxWeightKg(),
            request.maxVolumeM3(),
            true
        );

        FleetCapacity saved = capacityRepository.save(capacity);

        eventPublisher.publishCapacityUpdated(
            serviceId,
            Objects.requireNonNull(saved.getId()),
            saved.getZone().name(),
            saved.getVehicleType().name(),
            saved.getMaxDailyPackages(),
            saved.getCurrentBookedPackages(),
            saved.getAvailablePackages()
        );

        return toCapacityViewModel(saved);
    }

    @CacheEvict(value = "catalog_service_details", key = "#serviceId")
    public CapacityDetailViewModel updateCapacity(long serviceId, long capacityId, UpdateCapacityViewModel request) {
        // Lectura con bloqueo: una reserva concurrente no puede pisar esta edición ni al revés.
        FleetCapacity capacity = capacityRepository.findLockedById(capacityId)
            .orElseThrow(() -> new NoSuchElementException("Capacity not found with ID: " + capacityId));

        if (capacity.getService() == null || !Objects.equals(capacity.getService().getId(), serviceId)) {
            throw new IllegalArgumentException("Capacity " + capacityId + " does not belong to service " + serviceId);
        }

        if (request.maxDailyPackages() != null) {
            capacity.setMaxDailyPackages(request.maxDailyPackages());
        }
        if (request.currentBookedPackages() != null) {
            capacity.setCurrentBookedPackages(request.currentBookedPackages());
        }
        if (capacity.getCurrentBookedPackages() > capacity.getMaxDailyPackages()) {
            throw new IllegalArgumentException(
                "El máximo diario (" + capacity.getMaxDailyPackages()
                    + ") no puede ser menor a lo ya reservado (" + capacity.getCurrentBookedPackages() + ")"
            );
        }
        if (request.maxWeightKg() != null) {
            capacity.setMaxWeightKg(request.maxWeightKg());
        }
        if (request.maxVolumeM3() != null) {
            capacity.setMaxVolumeM3(request.maxVolumeM3());
        }
        if (request.active() != null) {
            capacity.setActive(request.active());
        }

        FleetCapacity updated = capacityRepository.save(capacity);

        eventPublisher.publishCapacityUpdated(
            serviceId,
            Objects.requireNonNull(updated.getId()),
            updated.getZone().name(),
            updated.getVehicleType().name(),
            updated.getMaxDailyPackages(),
            updated.getCurrentBookedPackages(),
            updated.getAvailablePackages()
        );

        return toCapacityViewModel(updated);
    }

    // --- Capacity Validation & Reservation for ms-rutaexpress-shipments ---

    @Transactional(readOnly = true)
    public CapacityCheckResultViewModel checkCapacity(long serviceId, CapacityCheckRequestViewModel request) {
        CatalogService service = serviceRepository.findById(serviceId)
            .orElseThrow(() -> new NoSuchElementException("Catalog service not found with ID: " + serviceId));

        if (!service.isActive() || service.getStatus() != ServiceStatus.ACTIVE) {
            return new CapacityCheckResultViewModel(
                serviceId,
                service.getCode(),
                request.zone(),
                false,
                null,
                0,
                0.0,
                0.0,
                "Service is inactive or suspended"
            );
        }

        List<FleetCapacity> availableCapacities = capacityRepository.findAvailableCapacities(
            serviceId,
            request.zone(),
            request.weightKg(),
            request.volumeM3()
        );

        // Misma regla que la reserva asíncrona: cualquier línea (del vehículo pedido, si se indica) con cupo suficiente.
        FleetCapacity candidate = availableCapacities.stream()
            .filter(c -> request.vehicleType() == null || c.getVehicleType() == request.vehicleType())
            .filter(c -> c.getAvailablePackages() >= request.packagesCount())
            .findFirst()
            .orElse(null);

        if (candidate != null) {
            return new CapacityCheckResultViewModel(
                serviceId,
                service.getCode(),
                request.zone(),
                true,
                candidate.getVehicleType(),
                candidate.getAvailablePackages(),
                candidate.getMaxWeightKg(),
                candidate.getMaxVolumeM3(),
                "Capacity available for dispatch"
            );
        }
        return new CapacityCheckResultViewModel(
            serviceId,
            service.getCode(),
            request.zone(),
            false,
            null,
            0,
            0.0,
            0.0,
            "No available capacity found matching vehicle, weight, volume or slot requirements"
        );
    }

    @CacheEvict(value = "catalog_service_details", key = "#serviceId")
    public CapacityReservationResultViewModel reserveCapacity(long serviceId, CapacityReservationViewModel request) {
        FleetCapacity capacity = capacityRepository.findLockedByServiceIdAndZoneAndVehicleType(
            serviceId, request.zone(), request.vehicleType()
        ).orElseThrow(() -> new NoSuchElementException(
            "No fleet capacity configured for service " + serviceId
                + " in zone " + request.zone() + " with vehicle " + request.vehicleType()
        ));

        if (!capacity.isActive()) {
            throw new IllegalStateException("Capacity line is inactive");
        }

        if (capacity.getAvailablePackages() < request.packagesCount()) {
            throw new IllegalStateException(
                "Insufficient capacity: only " + capacity.getAvailablePackages()
                    + " slots available, requested " + request.packagesCount()
            );
        }

        if (request.weightKg() > capacity.getMaxWeightKg()) {
            throw new IllegalStateException(
                "Package weight " + request.weightKg()
                    + " kg exceeds vehicle max allowed " + capacity.getMaxWeightKg() + " kg"
            );
        }

        if (request.volumeM3() > capacity.getMaxVolumeM3()) {
            throw new IllegalStateException(
                "Package volume " + request.volumeM3()
                    + " m3 exceeds vehicle max allowed " + capacity.getMaxVolumeM3() + " m3"
            );
        }

        capacity.setCurrentBookedPackages(capacity.getCurrentBookedPackages() + request.packagesCount());
        FleetCapacity updated = capacityRepository.save(capacity);

        eventPublisher.publishCapacityUpdated(
            serviceId,
            Objects.requireNonNull(updated.getId()),
            updated.getZone().name(),
            updated.getVehicleType().name(),
            updated.getMaxDailyPackages(),
            updated.getCurrentBookedPackages(),
            updated.getAvailablePackages()
        );

        return new CapacityReservationResultViewModel(
            serviceId,
            Objects.requireNonNull(updated.getId()),
            updated.getZone(),
            updated.getVehicleType(),
            request.packagesCount(),
            updated.getAvailablePackages(),
            true,
            "Capacity slot reserved successfully"
        );
    }

    @CacheEvict(value = "catalog_service_details", key = "#serviceId")
    public CapacityReservationResultViewModel releaseCapacity(long serviceId, CapacityReleaseViewModel request) {
        FleetCapacity capacity = capacityRepository.findLockedByServiceIdAndZoneAndVehicleType(
            serviceId, request.zone(), request.vehicleType()
        ).orElseThrow(() -> new NoSuchElementException(
            "No fleet capacity found for service " + serviceId
                + " in zone " + request.zone() + " with vehicle " + request.vehicleType()
        ));

        capacity.setCurrentBookedPackages(Math.max(capacity.getCurrentBookedPackages() - request.packagesCount(), 0));
        FleetCapacity updated = capacityRepository.save(capacity);

        eventPublisher.publishCapacityUpdated(
            serviceId,
            Objects.requireNonNull(updated.getId()),
            updated.getZone().name(),
            updated.getVehicleType().name(),
            updated.getMaxDailyPackages(),
            updated.getCurrentBookedPackages(),
            updated.getAvailablePackages()
        );

        return new CapacityReservationResultViewModel(
            serviceId,
            Objects.requireNonNull(updated.getId()),
            updated.getZone(),
            updated.getVehicleType(),
            -request.packagesCount(),
            updated.getAvailablePackages(),
            true,
            "Capacity slot released successfully"
        );
    }

    // --- Tariff Management ---

    @Transactional(readOnly = true)
    public List<TariffDetailViewModel> getTariffs(long serviceId) {
        return tariffRepository.findByServiceId(serviceId)
            .stream()
            .map(this::toTariffViewModel)
            .toList();
    }

    @CacheEvict(value = "catalog_service_details", key = "#serviceId")
    public TariffDetailViewModel addTariff(long serviceId, CreateTariffViewModel request) {
        CatalogService service = serviceRepository.findById(serviceId)
            .orElseThrow(() -> new NoSuchElementException("Catalog service not found with ID: " + serviceId));

        if (tariffRepository.findByServiceIdAndOriginZoneAndDestinationZone(
            serviceId, request.originZone(), request.destinationZone()
        ).isPresent()) {
            throw new IllegalArgumentException(
                "Tariff between origin '" + request.originZone() + "' and destination '" + request.destinationZone() + "' already exists"
            );
        }

        Tariff tariff = new Tariff(
            service,
            request.originZone(),
            request.destinationZone(),
            request.baseFare(),
            request.perKmRate(),
            request.perKgRate(),
            request.minFare(),
            true
        );

        Tariff saved = tariffRepository.save(tariff);

        eventPublisher.publishTariffUpdated(
            serviceId,
            Objects.requireNonNull(saved.getId()),
            saved.getOriginZone().name(),
            saved.getDestinationZone().name(),
            saved.getBaseFare(),
            saved.getPerKmRate(),
            saved.getPerKgRate(),
            saved.getMinFare()
        );

        return toTariffViewModel(saved);
    }

    @CacheEvict(value = "catalog_service_details", key = "#serviceId")
    public TariffDetailViewModel updateTariff(long serviceId, long tariffId, UpdateTariffViewModel request) {
        Tariff tariff = tariffRepository.findById(tariffId)
            .orElseThrow(() -> new NoSuchElementException("Tariff not found with ID: " + tariffId));

        if (tariff.getService() == null || !Objects.equals(tariff.getService().getId(), serviceId)) {
            throw new IllegalArgumentException("Tariff " + tariffId + " does not belong to service " + serviceId);
        }

        if (request.baseFare() != null) {
            tariff.setBaseFare(request.baseFare());
        }
        if (request.perKmRate() != null) {
            tariff.setPerKmRate(request.perKmRate());
        }
        if (request.perKgRate() != null) {
            tariff.setPerKgRate(request.perKgRate());
        }
        if (request.minFare() != null) {
            tariff.setMinFare(request.minFare());
        }
        if (request.active() != null) {
            tariff.setActive(request.active());
        }

        Tariff updated = tariffRepository.save(tariff);

        eventPublisher.publishTariffUpdated(
            serviceId,
            Objects.requireNonNull(updated.getId()),
            updated.getOriginZone().name(),
            updated.getDestinationZone().name(),
            updated.getBaseFare(),
            updated.getPerKmRate(),
            updated.getPerKgRate(),
            updated.getMinFare()
        );

        return toTariffViewModel(updated);
    }

    // --- Mappings between Model and ViewModels ---

    private ServiceDetailViewModel toDetailViewModel(CatalogService service) {
        List<CapacityDetailViewModel> capacityVms = service.getCapacities().stream()
            .map(this::toCapacityViewModel)
            .toList();
        List<TariffDetailViewModel> tariffVms = service.getTariffs().stream()
            .map(this::toTariffViewModel)
            .toList();

        int totalDaily = capacityVms.stream().mapToInt(CapacityDetailViewModel::maxDailyPackages).sum();
        int totalBooked = capacityVms.stream().mapToInt(CapacityDetailViewModel::currentBookedPackages).sum();
        double overallUtilization = totalDaily > 0
            ? ((double) totalBooked / (double) totalDaily) * 100.0
            : 0.0;

        boolean available = service.isActive()
            && service.getStatus() == ServiceStatus.ACTIVE
            && (totalDaily == 0 || totalBooked < totalDaily);

        return new ServiceDetailViewModel(
            service.getId() != null ? service.getId() : 0L,
            service.getCode(),
            service.getName(),
            service.getDescription(),
            service.getCategory(),
            service.getStatus(),
            service.getEstimatedDeliveryHours(),
            service.getBasePrice(),
            service.getPricePerKm(),
            service.getPricePerKg(),
            service.isActive(),
            available,
            totalDaily,
            totalBooked,
            overallUtilization,
            capacityVms,
            tariffVms,
            service.getCreatedAt(),
            service.getUpdatedAt()
        );
    }

    private ServiceSummaryViewModel toSummaryViewModel(CatalogService service) {
        int availableCount = (int) service.getCapacities().stream()
            .filter(c -> c.isActive() && !c.isFull())
            .count();
        return new ServiceSummaryViewModel(
            service.getId() != null ? service.getId() : 0L,
            service.getCode(),
            service.getName(),
            service.getCategory(),
            service.getStatus(),
            service.getEstimatedDeliveryHours(),
            service.getBasePrice(),
            service.isActive(),
            availableCount
        );
    }

    private CapacityDetailViewModel toCapacityViewModel(FleetCapacity capacity) {
        return new CapacityDetailViewModel(
            capacity.getId() != null ? capacity.getId() : 0L,
            capacity.getZone(),
            capacity.getVehicleType(),
            capacity.getMaxDailyPackages(),
            capacity.getCurrentBookedPackages(),
            capacity.getAvailablePackages(),
            capacity.getUtilizationPercentage(),
            capacity.isFull(),
            capacity.getMaxWeightKg(),
            capacity.getMaxVolumeM3(),
            capacity.isActive(),
            capacity.getUpdatedAt()
        );
    }

    private TariffDetailViewModel toTariffViewModel(Tariff tariff) {
        return new TariffDetailViewModel(
            tariff.getId() != null ? tariff.getId() : 0L,
            tariff.getOriginZone(),
            tariff.getDestinationZone(),
            tariff.getBaseFare(),
            tariff.getPerKmRate(),
            tariff.getPerKgRate(),
            tariff.getMinFare(),
            tariff.isActive(),
            tariff.getUpdatedAt()
        );
    }
}
