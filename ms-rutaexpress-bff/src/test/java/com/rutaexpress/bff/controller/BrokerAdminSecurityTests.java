package com.rutaexpress.bff.controller;

import com.rutaexpress.bff.config.SecurityConfig;
import com.rutaexpress.bff.service.MqAdminCliente;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BrokerAdminController.class)
@Import(SecurityConfig.class)
class BrokerAdminSecurityTests {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder decoder;

    @MockitoBean
    private MqAdminCliente mqAdmin;

    @Test
    void requiereTokenParaMonitoreo() throws Exception {
        mvc.perform(get("/api/bff/admin/mq/queues")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void reservaMonitoreoParaAdministradores() throws Exception {
        mvc.perform(get("/api/bff/admin/kafka/topics")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void impideProxyARecursosNoAutorizados() throws Exception {
        mvc.perform(get("/api/bff/admin/mq/users")).andExpect(status().isNotFound());
    }

    @Test
    void rechazaCrearUnaColaSinToken() throws Exception {
        mvc.perform(
                post("/api/bff/admin/mq/queues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"q.demo\"}")
        ).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void rechazaCrearUnaColaParaUnRolQueNoEsAdmin() throws Exception {
        mvc.perform(
                post("/api/bff/admin/mq/queues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"q.demo\"}")
        ).andExpect(status().isForbidden());
    }

    @Test
    void adminCreaUnaColaYRecibeElEstadoDelAdministrador() throws Exception {
        when(mqAdmin.enviar(
                eq(HttpMethod.POST),
                eq("/api/mq-admin/queues"),
                eq("admin-token"),
                any(),
                any(Object[].class)
        )).thenReturn(ResponseEntity.status(201).contentType(MediaType.APPLICATION_JSON).body("{\"name\":\"q.demo\"}"));

        MockHttpServletResponse response = mvc.perform(
                post("/api/bff/admin/mq/queues")
                        .with(jwt().jwt(j -> j.tokenValue("admin-token")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"q.demo\"}")
        )
                .andExpect(status().isCreated())
                .andExpect(content().json("{\"name\":\"q.demo\"}"))
                .andReturn().getResponse();

        assertEquals(MediaType.APPLICATION_JSON, MediaType.parseMediaType(response.getContentType()));
    }

    @Test
    void conservaEl400YElDetalleDeMqAdmin() throws Exception {
        String detalle = "{\"type\":\"about:blank\",\"title\":\"Bad Request\",\"status\":400,\"detail\":\"El nombre de la cola es obligatorio\"}";
        when(mqAdmin.enviar(
                eq(HttpMethod.POST),
                eq("/api/mq-admin/queues"),
                eq("admin-token"),
                any(),
                any(Object[].class)
        )).thenReturn(ResponseEntity.badRequest().contentType(MediaType.APPLICATION_PROBLEM_JSON).body(detalle));

        mvc.perform(
                post("/api/bff/admin/mq/queues")
                        .with(jwt().jwt(j -> j.tokenValue("admin-token")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}")
        )
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().json(detalle));
    }

    @Test
    void endpointsDeTuningErroresYDltDeKafkaRequierenAutenticacionYRolAdmin() throws Exception {
        mvc.perform(get("/api/bff/admin/kafka/tuning/health")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/bff/admin/kafka/tuning/status")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/bff/admin/kafka/tuning/sustained")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/bff/admin/kafka/errors/state")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/bff/admin/kafka/dlt/reprocess")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void endpointsDeTuningErroresYDltRechazanRolesDistintosAAdmin() throws Exception {
        mvc.perform(get("/api/bff/admin/kafka/tuning/health")).andExpect(status().isForbidden());
        mvc.perform(post("/api/bff/admin/kafka/tuning/load-test").param("count", "10")).andExpect(status().isForbidden());
        mvc.perform(post("/api/bff/admin/kafka/tuning/sustained")).andExpect(status().isForbidden());
        mvc.perform(post("/api/bff/admin/kafka/errors/simulate").param("scenario", "valido")).andExpect(status().isForbidden());
        mvc.perform(get("/api/bff/admin/kafka/dlt")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminAccedeAEndpointsDeTuningErroresYDltCuandoKafkaAdminNoEstaConfiguradoDevuelve503() throws Exception {
        mvc.perform(get("/api/bff/admin/kafka/tuning/health")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/bff/admin/kafka/tuning/status")).andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/bff/admin/kafka/tuning/load-test").param("count", "5").param("topic", "sensor-topic"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/bff/admin/kafka/tuning/sustained").param("messagesPerSecond", "100").param("seconds", "5"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/bff/admin/kafka/tuning/init")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/bff/admin/kafka/errors/state")).andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/bff/admin/kafka/errors/simulate").param("scenario", "valido"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/bff/admin/kafka/dlt")).andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/bff/admin/kafka/dlt/reprocess")).andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/bff/admin/kafka/topics").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"rutaexpress.demo\"}"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(delete("/api/bff/admin/kafka/topics/rutaexpress.demo")).andExpect(status().isServiceUnavailable());
        mvc.perform(put("/api/bff/admin/kafka/topics/rutaexpress.demo/configs").contentType(MediaType.APPLICATION_JSON).content("{\"configs\":{\"retention.ms\":\"300000\"}}"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(delete("/api/bff/admin/kafka/topics/rutaexpress.demo/configs/retention.ms")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/bff/admin/kafka/groups")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/bff/admin/kafka/groups/ms-rutaexpress-audit-group")).andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/bff/admin/kafka/groups/mi-grupo-educativo/reset-offsets").contentType(MediaType.APPLICATION_JSON).content("{\"topic\":\"tutorial-particiones\",\"strategy\":\"earliest\"}"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(delete("/api/bff/admin/kafka/groups/mi-grupo-educativo")).andExpect(status().isServiceUnavailable());
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void endpointsCrudDeTopicosYGruposKafkaRechazanRolesDistintosAAdmin() throws Exception {
        mvc.perform(post("/api/admin/kafka/topics").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"rutaexpress.demo\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/kafka/topics/rutaexpress.demo")).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/kafka/topics/rutaexpress.demo/partitions").contentType(MediaType.APPLICATION_JSON).content("{\"partitions\":6}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/kafka/topics/rutaexpress.demo/configs").contentType(MediaType.APPLICATION_JSON).content("{\"configs\":{\"retention.ms\":\"300000\"}}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/kafka/groups")).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/kafka/groups/mi-grupo-educativo/reset-offsets").contentType(MediaType.APPLICATION_JSON).content("{\"topic\":\"tutorial-particiones\",\"strategy\":\"earliest\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/kafka/groups/mi-grupo-educativo")).andExpect(status().isForbidden());
    }
}
