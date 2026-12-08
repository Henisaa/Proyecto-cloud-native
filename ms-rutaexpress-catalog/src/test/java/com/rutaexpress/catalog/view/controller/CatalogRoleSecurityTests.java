package com.rutaexpress.catalog.view.controller;

import com.rutaexpress.catalog.model.entity.CatalogService;
import com.rutaexpress.catalog.model.entity.FleetCapacity;
import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.ServiceStatus;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import com.rutaexpress.catalog.model.repository.CatalogServiceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Objects;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.security.enabled=true")
class CatalogRoleSecurityTests {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private CatalogServiceRepository repository;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private long seededServiceId = 0L;

    @BeforeEach
    void seed() {
        CatalogService service = repository.findByCode("ROLE-TEST-01").orElseGet(() -> {
            CatalogService fresh = new CatalogService(
                "ROLE-TEST-01",
                "Servicio",
                null,
                ServiceCategory.SAME_DAY,
                ServiceStatus.ACTIVE,
                6,
                1000.0,
                10.0,
                10.0,
                true
            );
            fresh.addCapacity(new FleetCapacity(
                null,
                ZoneType.URBAN_CENTER,
                VehicleType.VAN,
                20,
                2,
                1000.0,
                100.0,
                true
            ));
            return repository.save(fresh);
        });
        seededServiceId = Objects.requireNonNull(service.getId());
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    @DisplayName("cliente selecciona servicios sin obtener capacidades por ninguna proyeccion")
    void clienteSeleccionaServiciosSinObtenerCapacidadesPorNingunaProyeccion() throws Exception {
        mockMvc.perform(get("/api/catalog/services"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].availableCapacitiesCount").doesNotExist());

        for (String path : List.of("/api/catalog/services/" + seededServiceId, "/api/catalog/services/code/ROLE-TEST-01")) {
            mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.capacities").doesNotExist())
                .andExpect(jsonPath("$.data.totalDailyCapacity").doesNotExist())
                .andExpect(jsonPath("$.data.totalBookedPackages").doesNotExist())
                .andExpect(jsonPath("$.data.overallUtilizationPercentage").doesNotExist());
        }

        mockMvc.perform(get("/api/catalog/services/" + seededServiceId + "/capacities"))
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "AUDITOR")
    @DisplayName("auditor no consulta catalogo")
    void auditorNoConsultaCatalogo() throws Exception {
        mockMvc.perform(get("/api/catalog/services")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("catalogo rechaza anonimos")
    void catalogoRechazaAnonimos() throws Exception {
        mockMvc.perform(get("/api/catalog/services")).andExpect(status().isUnauthorized());
    }
}
