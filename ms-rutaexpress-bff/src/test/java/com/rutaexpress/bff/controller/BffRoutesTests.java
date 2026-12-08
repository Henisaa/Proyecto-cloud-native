package com.rutaexpress.bff.controller;

import com.rutaexpress.bff.config.SecurityConfig;
import com.rutaexpress.bff.model.dto.GatewayHealthDto;
import com.rutaexpress.bff.service.BffGatewayService;
import com.rutaexpress.bff.service.DownstreamException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Rutas nuevas por rol (matriz 10.2) y propagación del mensaje exacto del backend (P1-10, P1-16). */
@WebMvcTest(BffController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "app.security.enabled=true")
class BffRoutesTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BffGatewayService bffService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    @WithMockUser(roles = "CLIENTE")
    void unClientePuedeVerElResumenPeroNoLaLineaDeTiempoNiReintentar() throws Exception {
        when(bffService.fetchShipmentsSummary("")).thenReturn(Map.of("total", 1));

        mockMvc.perform(get("/api/bff/shipments/summary")).andExpect(status().isOk());
        mockMvc.perform(get("/api/bff/shipments/s-1/timeline")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/bff/shipments/s-1/capacity/retry")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "AUDITOR")
    void unAuditorVeLaLineaDeTiempoPeroNoCambiaEstados() throws Exception {
        when(bffService.fetchShipmentTimeline("s-1", "")).thenReturn(Map.of("events", List.of()));

        mockMvc.perform(get("/api/bff/shipments/s-1/timeline")).andExpect(status().isOk());
        mockMvc.perform(
                put("/api/bff/shipments/s-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACEPTADO\"}")
        ).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void unDespachadorReintentaLaReservaPeroNoEditaCapacidades() throws Exception {
        when(bffService.retryShipmentCapacity("s-1", "")).thenReturn(Map.of("id", "s-1"));

        mockMvc.perform(post("/api/bff/shipments/s-1/capacity/retry")).andExpect(status().isOk());
        mockMvc.perform(
                put("/api/bff/catalog/manage/services/1/capacities/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxDailyPackages\":10}")
        ).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void unAdminEditaCapacidadesYConsultaElEstadoDeLosServicios() throws Exception {
        when(bffService.updateCapacity(1L, 2L, Map.of("maxDailyPackages", 10), "")).thenReturn(Map.of("id", 2));
        when(bffService.getStatus()).thenReturn(new GatewayHealthDto(true, Map.of("catalog", "UP")));

        mockMvc.perform(
                put("/api/bff/catalog/manage/services/1/capacities/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxDailyPackages\":10}")
        ).andExpect(status().isOk());
        mockMvc.perform(get("/api/bff/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.services.catalog").value("UP"));
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void elEstadoDeLosServiciosEsSoloParaAdmin() throws Exception {
        mockMvc.perform(get("/api/bff/status")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void un409DelBackendLlegaAlClienteConSuMensajeExacto() throws Exception {
        when(bffService.changeShipmentStatus("s-1", "EN_BODEGA", "")).thenThrow(
                new DownstreamException(
                        HttpStatus.CONFLICT,
                        "{\"status\":409,\"message\":\"Capacidad rechazada: cancele el envío o reintente la reserva\"}",
                        "ms-rutaexpress-shipments"
                )
        );

        mockMvc.perform(
                put("/api/bff/shipments/s-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"EN_BODEGA\"}")
        )
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Capacidad rechazada: cancele el envío o reintente la reserva"));
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void unServicioCaidoResponde503ConUnMensajeClaro() throws Exception {
        when(bffService.fetchShipmentsSummary("")).thenThrow(
                new DownstreamException(HttpStatus.SERVICE_UNAVAILABLE, null, "ms-rutaexpress-shipments")
        );

        mockMvc.perform(get("/api/bff/shipments/summary"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").exists());
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void unJsonMalFormadoResponde400YNo500() throws Exception {
        mockMvc.perform(
                post("/api/bff/shipments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ no es json")
        ).andExpect(status().isBadRequest());
    }
}
