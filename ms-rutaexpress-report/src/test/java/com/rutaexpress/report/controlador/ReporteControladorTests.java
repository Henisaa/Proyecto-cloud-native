package com.rutaexpress.report.controlador;

import com.rutaexpress.report.configuracion.SeguridadConfig;
import com.rutaexpress.report.dominio.EstadoConteo;
import com.rutaexpress.report.dominio.ServicioConteo;
import com.rutaexpress.report.repositorio.ReporteEnvioRepositorio;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReporteControlador.class)
@Import(SeguridadConfig.class)
class ReporteControladorTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ReporteEnvioRepositorio repositorio;

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    @DisplayName("obtenerKpis retorna metricas calculadas correctamente")
    void obtenerKpisRetornaMetricasCalculadasCorrectamente() throws Exception {
        when(repositorio.countByCreatedAtGreaterThanEqual(any(OffsetDateTime.class))).thenReturn(120L);
        when(repositorio.findAverageLeadTimeSince(any(OffsetDateTime.class))).thenReturn(45.5);
        when(repositorio.countShipmentsByStatusSince(any(OffsetDateTime.class))).thenReturn(
                List.of(
                        new EstadoConteo("EN_RUTA", 50L),
                        new EstadoConteo("ENTREGADO", 70L)
                )
        );

        mockMvc.perform(get("/api/report/kpis?range=last24h"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalShipments").value(120))
                .andExpect(jsonPath("$.shipmentsPerHour").value(5.0))
                .andExpect(jsonPath("$.avgLeadTimeMinutes").value(45.5))
                .andExpect(jsonPath("$.activeShipmentsByStatus.EN_RUTA").value(50))
                .andExpect(jsonPath("$.activeShipmentsByStatus.ENTREGADO").value(70));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    @DisplayName("obtenerTopServicios calcula distribucion y porcentajes")
    void obtenerTopServiciosCalculaDistribucionYPorcentajes() throws Exception {
        when(repositorio.countByCreatedAtGreaterThanEqual(any(OffsetDateTime.class))).thenReturn(100L);
        when(repositorio.countShipmentsByServiceSince(any(OffsetDateTime.class))).thenReturn(
                List.of(
                        new ServicioConteo("EXPRESS", 60L),
                        new ServicioConteo("ESTANDAR", 40L)
                )
        );

        mockMvc.perform(get("/api/report/top-services?range=last7d"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].serviceType").value("EXPRESS"))
                .andExpect(jsonPath("$[0].totalShipments").value(60))
                .andExpect(jsonPath("$[0].percentage").value(60.0))
                .andExpect(jsonPath("$[1].serviceType").value("ESTANDAR"))
                .andExpect(jsonPath("$[1].totalShipments").value(40))
                .andExpect(jsonPath("$[1].percentage").value(40.0));
    }

    @Test
    @DisplayName("peticion sin autenticar es rechazada")
    void peticionSinAutenticarEsRechazada() throws Exception {
        mockMvc.perform(get("/api/report/kpis"))
                .andExpect(status().isUnauthorized());
    }
}
