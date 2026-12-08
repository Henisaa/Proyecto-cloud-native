package com.rutaexpress.catalog.viewmodel.service;

import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.ServiceStatus;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import com.rutaexpress.catalog.viewmodel.request.CapacityCheckRequestViewModel;
import com.rutaexpress.catalog.viewmodel.request.CapacityReleaseViewModel;
import com.rutaexpress.catalog.viewmodel.request.CapacityReservationViewModel;
import com.rutaexpress.catalog.viewmodel.request.CreateCapacityViewModel;
import com.rutaexpress.catalog.viewmodel.request.CreateServiceViewModel;
import com.rutaexpress.catalog.viewmodel.request.CreateTariffViewModel;
import com.rutaexpress.catalog.viewmodel.request.UpdateCapacityViewModel;
import com.rutaexpress.catalog.viewmodel.response.CapacityCheckResultViewModel;
import com.rutaexpress.catalog.viewmodel.response.CapacityDetailViewModel;
import com.rutaexpress.catalog.viewmodel.response.CapacityReservationResultViewModel;
import com.rutaexpress.catalog.viewmodel.response.ServiceDetailViewModel;
import com.rutaexpress.catalog.viewmodel.response.TariffDetailViewModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CatalogViewModelServiceTests {

    @Autowired
    private CatalogViewModelService viewModelService;

    @Test
    @DisplayName("should create and retrieve a new catalog service")
    void shouldCreateAndRetrieveNewCatalogService() {
        CreateServiceViewModel request = new CreateServiceViewModel(
            "SRV-TEST-01",
            "Test Courier Express",
            "Servicio rápido de prueba",
            ServiceCategory.EXPRESS,
            12,
            3000.0,
            250.0,
            100.0
        );

        ServiceDetailViewModel created = viewModelService.createService(request);

        assertTrue(created.id() > 0);
        assertEquals("SRV-TEST-01", created.code());
        assertEquals("Test Courier Express", created.name());
        assertEquals(ServiceStatus.ACTIVE, created.status());
        assertTrue(created.active());

        ServiceDetailViewModel retrieved = viewModelService.getServiceById(created.id());
        assertEquals("SRV-TEST-01", retrieved.code());
        assertEquals(12, retrieved.estimatedDeliveryHours());
    }

    @Test
    @DisplayName("should fail when creating service with duplicate code")
    void shouldFailWhenCreatingServiceWithDuplicateCode() {
        CreateServiceViewModel request = new CreateServiceViewModel(
            "SRV-DUP-01",
            "Duplicate Service",
            ServiceCategory.STANDARD
        );

        viewModelService.createService(request);

        assertThrows(IllegalArgumentException.class, () -> viewModelService.createService(request));
    }

    @Test
    @DisplayName("should add and update fleet capacity correctly")
    void shouldAddAndUpdateFleetCapacityCorrectly() {
        ServiceDetailViewModel service = viewModelService.createService(
            new CreateServiceViewModel("SRV-CAP-01", "Capacity Test Service", ServiceCategory.SAME_DAY)
        );

        CreateCapacityViewModel capacityRequest = new CreateCapacityViewModel(
            ZoneType.URBAN_CENTER,
            VehicleType.MOTORCYCLE,
            50,
            20.0,
            0.1
        );

        CapacityDetailViewModel capacity = viewModelService.addCapacity(service.id(), capacityRequest);

        assertEquals(50, capacity.maxDailyPackages());
        assertEquals(0, capacity.currentBookedPackages());
        assertEquals(50, capacity.availablePackages());
        assertFalse(capacity.isFull());

        // Update capacity booked packages
        CapacityDetailViewModel updatedCapacity = viewModelService.updateCapacity(
            service.id(),
            capacity.id(),
            new UpdateCapacityViewModel(null, 25, null, null, null)
        );

        assertEquals(25, updatedCapacity.currentBookedPackages());
        assertEquals(25, updatedCapacity.availablePackages());
        assertEquals(50.0, updatedCapacity.utilizationPercentage());
    }

    @Test
    @DisplayName("should check capacity availability for shipments service")
    void shouldCheckCapacityAvailabilityForShipmentsService() {
        ServiceDetailViewModel service = viewModelService.createService(
            new CreateServiceViewModel("SRV-CHK-01", "Shipments Check Service", ServiceCategory.EXPRESS)
        );

        viewModelService.addCapacity(
            service.id(),
            new CreateCapacityViewModel(ZoneType.URBAN_CENTER, VehicleType.VAN, 30, 500.0, 4.0)
        );

        // Check availability within limits
        CapacityCheckResultViewModel checkOk = viewModelService.checkCapacity(
            service.id(),
            new CapacityCheckRequestViewModel(ZoneType.URBAN_CENTER, 15.0, 0.2, VehicleType.VAN, 2)
        );

        assertTrue(checkOk.available());
        assertEquals(VehicleType.VAN, checkOk.vehicleTypeSelected());
        assertEquals(30, checkOk.remainingSlots());

        // Check availability exceeding weight limit
        CapacityCheckResultViewModel checkFailWeight = viewModelService.checkCapacity(
            service.id(),
            new CapacityCheckRequestViewModel(ZoneType.URBAN_CENTER, 600.0, 0.2, VehicleType.VAN, 1)
        );

        assertFalse(checkFailWeight.available());
    }

    @Test
    @DisplayName("should reserve and release capacity slot")
    void shouldReserveAndReleaseCapacitySlot() {
        ServiceDetailViewModel service = viewModelService.createService(
            new CreateServiceViewModel("SRV-RES-01", "Reservation Service", ServiceCategory.STANDARD)
        );

        viewModelService.addCapacity(
            service.id(),
            new CreateCapacityViewModel(ZoneType.URBAN_PERIPHERY, VehicleType.MOTORCYCLE, 10, 25.0, 0.15)
        );

        // Reserve 2 packages
        CapacityReservationResultViewModel reservation = viewModelService.reserveCapacity(
            service.id(),
            new CapacityReservationViewModel(ZoneType.URBAN_PERIPHERY, VehicleType.MOTORCYCLE, 2, 5.0, 0.02)
        );

        assertTrue(reservation.success());
        assertEquals(8, reservation.remainingCapacity());

        // Release 1 package
        CapacityReservationResultViewModel release = viewModelService.releaseCapacity(
            service.id(),
            new CapacityReleaseViewModel(ZoneType.URBAN_PERIPHERY, VehicleType.MOTORCYCLE, 1)
        );

        assertTrue(release.success());
        assertEquals(9, release.remainingCapacity());
    }

    @Test
    @DisplayName("should configure and retrieve tariffs for a service")
    void shouldConfigureAndRetrieveTariffsForService() {
        ServiceDetailViewModel service = viewModelService.createService(
            new CreateServiceViewModel("SRV-TAR-01", "Tariff Service", ServiceCategory.EXPRESS)
        );

        CreateTariffViewModel tariffRequest = new CreateTariffViewModel(
            ZoneType.URBAN_CENTER,
            ZoneType.URBAN_PERIPHERY,
            5000.0,
            350.0,
            120.0,
            5000.0
        );

        TariffDetailViewModel tariff = viewModelService.addTariff(service.id(), tariffRequest);

        assertEquals(5000.0, tariff.baseFare());
        assertEquals(350.0, tariff.perKmRate());
        assertEquals(120.0, tariff.perKgRate());
        assertTrue(tariff.active());

        List<TariffDetailViewModel> tariffsList = viewModelService.getTariffs(service.id());
        assertEquals(1, tariffsList.size());
        assertEquals(ZoneType.URBAN_CENTER, tariffsList.get(0).originZone());
    }
}
