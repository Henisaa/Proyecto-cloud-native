package com.rutaexpress.audit.controlador;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rutaexpress.audit.configuracion.SeguridadConfig;
import com.rutaexpress.audit.dominio.EventoAuditoria;
import com.rutaexpress.audit.repositorio.AuditoriaRepositorio;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AuditoriaControlador.class)
@Import(SeguridadConfig.class)
class AuditoriaControladorTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private AuditoriaRepositorio auditoriaRepositorio;

    private EventoAuditoria mockEvento(Long id, String idEntidad, String tipoEntidad) {
        return new EventoAuditoria(
                id,
                idEntidad,
                tipoEntidad,
                "ESTADO_ACTUALIZADO",
                "ms-rutaexpress-shipments",
                "{\"estado\":\"EN_RUTA\"}",
                "admin@rutaexpress.cl",
                Instant.now(),
                null
        );
    }

    @Test
    @WithMockUser(username = "auditor", roles = {"AUDITOR"})
    @DisplayName("listarTodos retorna lista de eventos de auditoria")
    void listarTodosRetornaListaDeEventosDeAuditoria() throws Exception {
        List<EventoAuditoria> eventos = List.of(
                mockEvento(1L, "ENV-001", "ENVIO"),
                mockEvento(2L, "ENV-002", "ENVIO")
        );
        when(auditoriaRepositorio.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(eventos));

        mockMvc.perform(get("/api/audit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].idEntidad").value("ENV-001"))
                .andExpect(jsonPath("$[1].idEntidad").value("ENV-002"));
    }

    @Test
    @WithMockUser(username = "auditor", roles = {"AUDITOR"})
    @DisplayName("obtenerPorEntidad retorna timeline filtrado por idEntidad")
    void obtenerPorEntidadRetornaTimelineFiltradoPorIdEntidad() throws Exception {
        List<EventoAuditoria> eventos = List.of(mockEvento(1L, "ENV-999", "ENVIO"));
        when(auditoriaRepositorio.findByIdEntidadOrderByFechaEventoDesc("ENV-999")).thenReturn(eventos);

        mockMvc.perform(get("/api/audit/entidad/ENV-999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].idEntidad").value("ENV-999"))
                .andExpect(jsonPath("$[0].tipoEvento").value("ESTADO_ACTUALIZADO"));
    }

    @Test
    @WithMockUser(username = "auditor", roles = {"AUDITOR"})
    @DisplayName("obtenerPorTipo retorna eventos filtrados por tipo de entidad")
    void obtenerPorTipoRetornaEventosFiltradosPorTipoDeEntidad() throws Exception {
        List<EventoAuditoria> eventos = List.of(mockEvento(1L, "ENV-001", "ENVIO"));
        when(auditoriaRepositorio.findByTipoEntidadOrderByFechaEventoDesc("ENVIO")).thenReturn(eventos);

        mockMvc.perform(get("/api/audit/tipo/ENVIO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].tipoEntidad").value("ENVIO"));
    }

    @Test
    @DisplayName("peticion sin autenticacion a api audit retorna 401 Unauthorized")
    void peticionSinAutenticacionAApiAuditRetorna401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/audit"))
                .andExpect(status().isUnauthorized());
    }
}
