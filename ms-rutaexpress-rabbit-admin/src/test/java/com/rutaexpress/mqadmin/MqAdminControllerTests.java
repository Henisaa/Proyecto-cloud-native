package com.rutaexpress.mqadmin;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MqAdminController.class)
@Import(SeguridadConfig.class)
class MqAdminControllerTests {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private MqAdminService monitor;
    @MockitoBean
    private RabbitAdminService admin;
    @MockitoBean
    private JwtDecoder decoder;

    @Test
    @WithMockUser(roles = "ADMIN")
    void rechazaUnaColaSinNombreCon400AntesDeLlamarAlBroker() throws Exception {
        mvc.perform(post("/api/mq-admin/queues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("nombre de la cola")));
        verifyNoInteractions(admin);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void creaUnaColaYResponde201() throws Exception {
        when(admin.crearCola(any())).thenReturn(Map.of("name", "q.prueba", "created", true));

        mvc.perform(post("/api/mq-admin/queues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"q.prueba\",\"ttlMs\":60000}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("q.prueba"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void responde400ConElMotivoCuandoElServicioRechazaLaConfiguracion() throws Exception {
        when(admin.crearExchange(any()))
                .thenThrow(new IllegalArgumentException("El tipo de exchange 'x' no es válido"));

        mvc.perform(post("/api/mq-admin/exchanges")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ex.prueba\",\"type\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("no es válido")));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void responde409AlEliminarLaTopologiaProtegidaSinForce() throws Exception {
        when(admin.eliminarCola("q.rutaexpress.command", false))
                .thenThrow(new ConflictoException("protegida: use force=true"));

        mvc.perform(delete("/api/mq-admin/queues/q.rutaexpress.command"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("force=true")));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void responde503CuandoNingunNodoDeRabbitMqResponde() throws Exception {
        when(monitor.colas()).thenThrow(new BrokerNoDisponibleException("Ningún nodo responde"));

        mvc.perform(get("/api/mq-admin/queues"))
                .andExpect(status().isServiceUnavailable());
    }
}
