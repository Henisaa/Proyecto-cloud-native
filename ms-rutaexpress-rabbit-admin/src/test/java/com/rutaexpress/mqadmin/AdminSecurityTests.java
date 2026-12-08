package com.rutaexpress.mqadmin;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MqAdminController.class)
@Import(SeguridadConfig.class)
class AdminSecurityTests {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private MqAdminService monitor;
    @MockitoBean
    private RabbitAdminService admin;
    @MockitoBean
    private JwtDecoder decoder;

    @Test
    void rechazaAccesoAnonimo() throws Exception {
        mvc.perform(get("/api/mq-admin/queues")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    void rechazaAccesoSinRolAdministrador() throws Exception {
        mvc.perform(get("/api/mq-admin/queues")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void rechazaCrearColasSinRolAdministrador() throws Exception {
        mvc.perform(post("/api/mq-admin/queues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"q.prueba\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void permiteConsultasDeAdministrador() throws Exception {
        when(monitor.colas()).thenReturn(List.of());
        mvc.perform(get("/api/mq-admin/queues")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void rechazaRetencionInvalidaAntesDeConsultarElBroker() throws Exception {
        mvc.perform(put("/api/mq-admin/retention")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"commandTtlMs\":0,\"dlqTtlMs\":0,\"maxLength\":0}"))
                .andExpect(status().isBadRequest());
    }
}
