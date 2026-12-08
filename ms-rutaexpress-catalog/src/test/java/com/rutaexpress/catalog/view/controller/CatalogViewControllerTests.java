package com.rutaexpress.catalog.view.controller;

import com.rutaexpress.catalog.model.entity.CatalogService;
import com.rutaexpress.catalog.model.entity.FleetCapacity;
import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.ServiceStatus;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import com.rutaexpress.catalog.model.repository.CatalogServiceRepository;
import com.rutaexpress.catalog.viewmodel.request.CapacityCheckRequestViewModel;
import com.rutaexpress.catalog.viewmodel.request.CreateServiceViewModel;
import com.rutaexpress.catalog.viewmodel.request.UpdateStatusViewModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.Objects;
import java.util.Optional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CatalogViewControllerTests {

    private static final JsonMapper TEST_MAPPER = JsonMapper.builder().findAndAddModules().build();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CatalogServiceRepository serviceRepository;

    private long seededServiceId = 1L;

    @BeforeEach
    void setUp() {
        Optional<CatalogService> existing = serviceRepository.findByCode("SRV-EXP-01");
        if (existing.isPresent()) {
            CatalogService service = existing.get();
            service.setStatus(ServiceStatus.ACTIVE);
            service.setActive(true);
            serviceRepository.save(service);
            seededServiceId = Objects.requireNonNull(service.getId());
        } else {
            CatalogService service = new CatalogService(
                "SRV-EXP-01",
                "RutaExpress Mismo Día",
                "Entrega urgente express garantizada",
                ServiceCategory.SAME_DAY,
                ServiceStatus.ACTIVE,
                6,
                4500.0,
                350.0,
                150.0,
                true
            );
            service.addCapacity(new FleetCapacity(
                null,
                ZoneType.URBAN_CENTER,
                VehicleType.MOTORCYCLE,
                60,
                15,
                15.0,
                0.08,
                true
            ));
            CatalogService saved = serviceRepository.save(service);
            seededServiceId = Objects.requireNonNull(saved.getId());
        }
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("JSON invalido responde ProblemDetail con identificador de correlacion")
    void jsonInvalidoRespondeProblemDetailConIdentificadorDeCorrelacion() throws Exception {
        mockMvc.perform(post("/api/catalog/services").contentType(MediaType.APPLICATION_JSON).content("{"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.type").value("about:blank"))
            .andExpect(jsonPath("$.instance").value("/api/catalog/services"))
            .andExpect(jsonPath("$.detail").isNotEmpty())
            .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("GET services should return 200 and list of services")
    void getServicesShouldReturn200AndListOfServices() throws Exception {
        mockMvc.perform(get("/api/catalog/services"))
            .andDo(print())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    @DisplayName("GET service by id should return 200 for seeded service with CLIENTE role")
    void getServiceByIdShouldReturn200ForSeededServiceWithClienteRole() throws Exception {
        mockMvc.perform(get("/api/catalog/services/" + seededServiceId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.code").value("SRV-EXP-01"))
            .andExpect(jsonPath("$.data.category").value("SAME_DAY"))
            .andExpect(jsonPath("$.data.isAvailable").exists())
            .andExpect(jsonPath("$.data.capacities[0].isFull").exists());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("GET service by unknown id should return 404")
    void getServiceByUnknownIdShouldReturn404() throws Exception {
        mockMvc.perform(get("/api/catalog/services/99999"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("POST service with valid body should return 201 Created for ADMIN role")
    void postServiceWithValidBodyShouldReturn201CreatedForAdminRole() throws Exception {
        CreateServiceViewModel request = new CreateServiceViewModel(
            "SRV-POST-01",
            "Nuevo Courier Express",
            "Servicio añadido vía endpoint REST",
            ServiceCategory.EXPRESS,
            8,
            4000.0,
            300.0,
            150.0
        );

        mockMvc.perform(
            post("/api/catalog/services")
                .contentType(MediaType.APPLICATION_JSON)
                .content(TEST_MAPPER.writeValueAsString(request))
        )
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.code").value("SRV-POST-01"))
            .andExpect(jsonPath("$.data.name").value("Nuevo Courier Express"));
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    @DisplayName("POST service should return 403 Forbidden for CLIENTE role")
    void postServiceShouldReturn403ForbiddenForClienteRole() throws Exception {
        CreateServiceViewModel request = new CreateServiceViewModel(
            "SRV-FORBIDDEN",
            "Unauthorized Service Creation",
            ServiceCategory.EXPRESS
        );

        mockMvc.perform(
            post("/api/catalog/services")
                .contentType(MediaType.APPLICATION_JSON)
                .content(TEST_MAPPER.writeValueAsString(request))
        )
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("POST service with invalid blank fields should return 400 Bad Request")
    void postServiceWithInvalidBlankFieldsShouldReturn400BadRequest() throws Exception {
        CreateServiceViewModel invalidRequest = new CreateServiceViewModel(
            "",
            "",
            ServiceCategory.STANDARD
        );

        mockMvc.perform(
            post("/api/catalog/services")
                .contentType(MediaType.APPLICATION_JSON)
                .content(TEST_MAPPER.writeValueAsString(invalidRequest))
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.validationErrors").isMap());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("PATCH service status should update operative status")
    void patchServiceStatusShouldUpdateOperativeStatus() throws Exception {
        UpdateStatusViewModel statusUpdate = new UpdateStatusViewModel(ServiceStatus.SUSPENDED);

        mockMvc.perform(
            patch("/api/catalog/services/" + seededServiceId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content(TEST_MAPPER.writeValueAsString(statusUpdate))
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("SUSPENDED"));
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    @DisplayName("POST capacity check should respond with availability calculation")
    void postCapacityCheckShouldRespondWithAvailabilityCalculation() throws Exception {
        CapacityCheckRequestViewModel checkRequest = new CapacityCheckRequestViewModel(
            ZoneType.URBAN_CENTER,
            5.0,
            0.05,
            VehicleType.MOTORCYCLE,
            1
        );

        mockMvc.perform(
            post("/api/catalog/services/" + seededServiceId + "/capacity/check")
                .contentType(MediaType.APPLICATION_JSON)
                .content(TEST_MAPPER.writeValueAsString(checkRequest))
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.serviceCode").value("SRV-EXP-01"))
            .andExpect(jsonPath("$.data.available").value(true));
    }
}
