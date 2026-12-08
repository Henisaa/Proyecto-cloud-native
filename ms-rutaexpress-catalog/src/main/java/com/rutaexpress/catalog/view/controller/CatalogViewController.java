package com.rutaexpress.catalog.view.controller;

import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.ServiceStatus;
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
import com.rutaexpress.catalog.viewmodel.response.ApiResponseViewModel;
import com.rutaexpress.catalog.viewmodel.response.CapacityCheckResultViewModel;
import com.rutaexpress.catalog.viewmodel.response.CapacityDetailViewModel;
import com.rutaexpress.catalog.viewmodel.response.CapacityReservationResultViewModel;
import com.rutaexpress.catalog.viewmodel.response.ServiceDetailViewModel;
import com.rutaexpress.catalog.viewmodel.response.ServiceSummaryViewModel;
import com.rutaexpress.catalog.viewmodel.response.TariffDetailViewModel;
import com.rutaexpress.catalog.viewmodel.service.CatalogViewModelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/catalog")
@Tag(name = "Catalog Microservice", description = "Servicios, tarifas y capacidad de flota para RutaExpress")
@SecurityRequirement(name = "BearerAuth")
public class CatalogViewController {

    private static final Set<String> INTERNAL_ROLES = Set.of("ROLE_ADMIN", "ROLE_DESPACHADOR");
    private static final Set<String> HIDDEN_CAPACITY_FIELDS = Set.of(
        "capacities",
        "totalDailyCapacity",
        "totalBookedPackages",
        "overallUtilizationPercentage",
        "availableCapacitiesCount"
    );

    private final CatalogViewModelService viewModelService;
    private final ObjectMapper objectMapper;
    private final boolean securityEnabled;

    public CatalogViewController(
        CatalogViewModelService viewModelService,
        ObjectMapper objectMapper,
        @Value("${app.security.enabled:true}") boolean securityEnabled
    ) {
        this.viewModelService = viewModelService;
        this.objectMapper = objectMapper;
        this.securityEnabled = securityEnabled;
    }

    // ----------------------------------------------------
    // Endpoints de Servicios (/api/catalog/services)
    // ----------------------------------------------------

    @GetMapping("/services")
    @Operation(summary = "Listar catálogo de servicios", description = "Obtiene los servicios disponibles con filtros opcionales por categoría, estado y activo.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Lista de servicios recuperada exitosamente"),
        @ApiResponse(responseCode = "401", description = "No autenticado"),
        @ApiResponse(responseCode = "403", description = "Acceso denegado")
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    public ResponseEntity<ApiResponseViewModel<List<Object>>> listServices(
        @RequestParam(required = false) ServiceCategory category,
        @RequestParam(required = false) ServiceStatus status,
        @RequestParam(required = false) Boolean active
    ) {
        List<ServiceSummaryViewModel> services = viewModelService.getAllServices(category, status, active);
        List<Object> visible = services.stream().map(this::visibleService).toList();
        return ResponseEntity.ok(new ApiResponseViewModel<>("Services retrieved successfully", visible));
    }

    @GetMapping("/services/{id}")
    @Operation(summary = "Obtener detalle de un servicio", description = "Obtiene la ficha técnica completa de un servicio incluyendo capacidades de flota y tarifas.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Servicio encontrado"),
        @ApiResponse(responseCode = "404", description = "Servicio no encontrado")
    })
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    public ResponseEntity<ApiResponseViewModel<Object>> getServiceById(@PathVariable long id) {
        ServiceDetailViewModel service = viewModelService.getServiceById(id);
        return ResponseEntity.ok(new ApiResponseViewModel<>("Service retrieved successfully", visibleService(service)));
    }

    @GetMapping("/services/code/{code}")
    @Operation(summary = "Obtener servicio por código", description = "Búsqueda de servicio por código único de negocio (ej. SRV-EXP-01).")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    public ResponseEntity<ApiResponseViewModel<Object>> getServiceByCode(@PathVariable String code) {
        ServiceDetailViewModel service = viewModelService.getServiceByCode(code);
        return ResponseEntity.ok(new ApiResponseViewModel<>("Service retrieved successfully", visibleService(service)));
    }

    @PostMapping("/services")
    @Operation(summary = "Crear nuevo servicio de catálogo", description = "Registra un nuevo servicio de courier / despacho en el catálogo.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Servicio creado exitosamente"),
        @ApiResponse(responseCode = "400", description = "Datos de entrada inválidos"),
        @ApiResponse(responseCode = "409", description = "Código de servicio ya existente")
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponseViewModel<Object>> createService(
        @Valid @RequestBody CreateServiceViewModel request
    ) {
        ServiceDetailViewModel created = viewModelService.createService(request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(new ApiResponseViewModel<>("Service created successfully", created));
    }

    @PutMapping("/services/{id}")
    @Operation(summary = "Actualizar servicio", description = "Actualiza los datos comerciales, precios base y tiempos del servicio.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Servicio actualizado exitosamente"),
        @ApiResponse(responseCode = "404", description = "Servicio no encontrado")
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponseViewModel<Object>> updateService(
        @PathVariable long id,
        @Valid @RequestBody UpdateServiceViewModel request
    ) {
        ServiceDetailViewModel updated = viewModelService.updateService(id, request);
        return ResponseEntity.ok(new ApiResponseViewModel<>("Service updated successfully", updated));
    }

    @PatchMapping("/services/{id}/status")
    @Operation(summary = "Cambiar estado del servicio", description = "Actualiza el estado operativo (ACTIVO, INACTIVO, SUSPENDIDO).")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponseViewModel<Object>> updateStatus(
        @PathVariable long id,
        @Valid @RequestBody UpdateStatusViewModel request
    ) {
        ServiceDetailViewModel updated = viewModelService.updateServiceStatus(id, request);
        return ResponseEntity.ok(new ApiResponseViewModel<>("Service status updated successfully", updated));
    }

    @DeleteMapping("/services/{id}")
    @Operation(summary = "Desactivar servicio (baja lógica)", description = "Pasa el servicio a inactivo y suspende su oferta comercial.")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponseViewModel<Void>> deleteService(@PathVariable long id) {
        viewModelService.deleteService(id);
        return ResponseEntity.ok(new ApiResponseViewModel<>("Service deactivated successfully", null));
    }

    // ----------------------------------------------------
    // Endpoints de Capacidad de Flota (/capacities)
    // ----------------------------------------------------

    @GetMapping("/services/{id}/capacities")
    @Operation(summary = "Listar capacidades de flota para un servicio")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR')")
    public ResponseEntity<ApiResponseViewModel<List<CapacityDetailViewModel>>> getCapacities(@PathVariable long id) {
        List<CapacityDetailViewModel> capacities = viewModelService.getCapacities(id);
        return ResponseEntity.ok(new ApiResponseViewModel<>("Capacities retrieved successfully", capacities));
    }

    @PostMapping("/services/{id}/capacities")
    @Operation(summary = "Agregar capacidad de flota a un servicio")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponseViewModel<CapacityDetailViewModel>> addCapacity(
        @PathVariable long id,
        @Valid @RequestBody CreateCapacityViewModel request
    ) {
        CapacityDetailViewModel capacity = viewModelService.addCapacity(id, request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(new ApiResponseViewModel<>("Capacity added successfully", capacity));
    }

    @PutMapping("/services/{id}/capacities/{capacityId}")
    @Operation(summary = "Actualizar capacidad de flota")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponseViewModel<CapacityDetailViewModel>> updateCapacity(
        @PathVariable long id,
        @PathVariable long capacityId,
        @Valid @RequestBody UpdateCapacityViewModel request
    ) {
        CapacityDetailViewModel capacity = viewModelService.updateCapacity(id, capacityId, request);
        return ResponseEntity.ok(new ApiResponseViewModel<>("Capacity updated successfully", capacity));
    }

    // ----------------------------------------------------
    // Conexión con Envíos (Shipments): Consulta & Reserva de Capacidad
    // ----------------------------------------------------

    @PostMapping("/services/{id}/capacity/check")
    @Operation(
        summary = "Verificar disponibilidad de capacidad (para ms-rutaexpress-shipments)",
        description = "Consulta si existe flota disponible para transportar paquetes con peso y volumen determinados en la zona."
    )
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    public ResponseEntity<ApiResponseViewModel<CapacityCheckResultViewModel>> checkCapacity(
        @PathVariable long id,
        @Valid @RequestBody CapacityCheckRequestViewModel request
    ) {
        CapacityCheckResultViewModel result = viewModelService.checkCapacity(id, request);
        String message = result.available() ? "Capacity is available" : "No capacity available";
        return ResponseEntity.ok(new ApiResponseViewModel<>(message, result));
    }

    @PostMapping("/services/{id}/capacity/reserve")
    @Operation(
        summary = "Reservar cupo de capacidad para un envío",
        description = "Bloquea o incrementa la capacidad ocupada al crear un envío en ms-rutaexpress-shipments."
    )
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR')")
    public ResponseEntity<ApiResponseViewModel<CapacityReservationResultViewModel>> reserveCapacity(
        @PathVariable long id,
        @Valid @RequestBody CapacityReservationViewModel request
    ) {
        CapacityReservationResultViewModel result = viewModelService.reserveCapacity(id, request);
        return ResponseEntity.ok(new ApiResponseViewModel<>(result.message(), result));
    }

    @PostMapping("/services/{id}/capacity/release")
    @Operation(
        summary = "Liberar cupo de capacidad de un envío cancelado",
        description = "Disminuye la capacidad ocupada cuando un envío es cancelado."
    )
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR')")
    public ResponseEntity<ApiResponseViewModel<CapacityReservationResultViewModel>> releaseCapacity(
        @PathVariable long id,
        @Valid @RequestBody CapacityReleaseViewModel request
    ) {
        CapacityReservationResultViewModel result = viewModelService.releaseCapacity(id, request);
        return ResponseEntity.ok(new ApiResponseViewModel<>(result.message(), result));
    }

    // ----------------------------------------------------
    // Endpoints de Tarifas (/tariffs)
    // ----------------------------------------------------

    @GetMapping("/services/{id}/tariffs")
    @Operation(summary = "Listar tarifas de un servicio")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    public ResponseEntity<ApiResponseViewModel<List<TariffDetailViewModel>>> getTariffs(@PathVariable long id) {
        List<TariffDetailViewModel> tariffs = viewModelService.getTariffs(id);
        return ResponseEntity.ok(new ApiResponseViewModel<>("Tariffs retrieved successfully", tariffs));
    }

    @PostMapping("/services/{id}/tariffs")
    @Operation(summary = "Configurar nueva tarifa zonal para un servicio")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponseViewModel<TariffDetailViewModel>> addTariff(
        @PathVariable long id,
        @Valid @RequestBody CreateTariffViewModel request
    ) {
        TariffDetailViewModel tariff = viewModelService.addTariff(id, request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(new ApiResponseViewModel<>("Tariff configured successfully", tariff));
    }

    @PutMapping("/services/{id}/tariffs/{tariffId}")
    @Operation(summary = "Actualizar valores de una tarifa")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponseViewModel<TariffDetailViewModel>> updateTariff(
        @PathVariable long id,
        @PathVariable long tariffId,
        @Valid @RequestBody UpdateTariffViewModel request
    ) {
        TariffDetailViewModel tariff = viewModelService.updateTariff(id, tariffId, request);
        return ResponseEntity.ok(new ApiResponseViewModel<>("Tariff updated successfully", tariff));
    }

    private Object visibleService(Object service) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean internal = !securityEnabled || (
            authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> INTERNAL_ROLES.contains(a.getAuthority()))
        );
        if (internal) {
            return service;
        }
        Map<?, ?> fields = objectMapper.convertValue(service, Map.class);
        Map<Object, Object> filtered = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : fields.entrySet()) {
            if (!HIDDEN_CAPACITY_FIELDS.contains(String.valueOf(entry.getKey()))) {
                filtered.put(entry.getKey(), entry.getValue());
            }
        }
        return filtered;
    }
}
