package com.rutaexpress.kafkaadmin;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(KafkaAdminController.class)
@Import(SeguridadConfig.class)
class AdminSecurityTests {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private KafkaAdminService service;

    @MockitoBean
    private JwtDecoder decoder;

    @Test
    void rechazaAccesoAnonimo() throws Exception {
        mvc.perform(get("/api/kafka-admin/topics")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = {"CLIENTE"})
    void rechazaAccesoSinRolAdministrador() throws Exception {
        mvc.perform(get("/api/kafka-admin/topics")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = {"ADMIN"})
    void permiteConsultasDeAdministrador() throws Exception {
        when(service.topics()).thenReturn(List.of());
        mvc.perform(get("/api/kafka-admin/topics")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = {"ADMIN"})
    void rechazaConfiguracionInvalidaAntesDeConsultarBroker() throws Exception {
        mvc.perform(post("/api/kafka-admin/topics")
            .contentType("application/json")
            .content("""
                {"name":"system-topic","partitions":0,"replicas":0,"retentionMs":0,"cleanupPolicy":"unknown"}
                """))
            .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = {"DESPACHADOR"})
    void rechazaOperacionesCrudYDeGruposSinRolAdmin() throws Exception {
        mvc.perform(delete("/api/kafka-admin/topics/rutaexpress.demo.ep5")).andExpect(status().isForbidden());
        mvc.perform(put("/api/kafka-admin/topics/shipments.events/configs")
            .contentType("application/json")
            .content("""
                {"configs":{"retention.ms":"300000"}}
                """)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/kafka-admin/topics/shipments.events/configs/retention.ms")).andExpect(status().isForbidden());
        mvc.perform(get("/api/kafka-admin/groups")).andExpect(status().isForbidden());
        mvc.perform(get("/api/kafka-admin/groups/ms-rutaexpress-audit-group")).andExpect(status().isForbidden());
        mvc.perform(post("/api/kafka-admin/groups/mi-grupo-educativo/reset-offsets")
            .contentType("application/json")
            .content("""
                {"topic":"tutorial-particiones","strategy":"earliest"}
                """)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/kafka-admin/groups/mi-grupo-educativo")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = {"ADMIN"})
    void adminEjecutaEliminacionConfigsYConsultaDeGrupos() throws Exception {
        when(service.deleteTopic("rutaexpress.demo.ep5", false))
            .thenReturn(Map.of("name", "rutaexpress.demo.ep5", "deleted", true));
        when(service.updateConfigs("shipments.events", new TopicConfigUpdateRequest(Map.of("retention.ms", "300000"))))
            .thenReturn(Map.of("name", "shipments.events"));
        when(service.deleteConfig("shipments.events", "retention.ms"))
            .thenReturn(Map.of("name", "shipments.events"));
        when(service.listGroups())
            .thenReturn(List.of(Map.of("groupId", "ms-rutaexpress-audit-group", "state", "STABLE")));
        when(service.describeGroup("ms-rutaexpress-audit-group"))
            .thenReturn(Map.of("groupId", "ms-rutaexpress-audit-group", "state", "STABLE"));
        when(service.resetGroupOffsets("mi-grupo-educativo", new ResetOffsetsRequest("tutorial-particiones", "earliest")))
            .thenReturn(Map.of("groupId", "mi-grupo-educativo", "strategy", "earliest"));
        when(service.deleteGroup("mi-grupo-educativo", false))
            .thenReturn(Map.of("groupId", "mi-grupo-educativo", "deleted", true));

        mvc.perform(delete("/api/kafka-admin/topics/rutaexpress.demo.ep5")).andExpect(status().isOk());
        mvc.perform(put("/api/kafka-admin/topics/shipments.events/configs")
            .contentType("application/json")
            .content("""
                {"configs":{"retention.ms":"300000"}}
                """)).andExpect(status().isOk());
        mvc.perform(delete("/api/kafka-admin/topics/shipments.events/configs/retention.ms")).andExpect(status().isOk());
        mvc.perform(get("/api/kafka-admin/groups")).andExpect(status().isOk());
        mvc.perform(get("/api/kafka-admin/groups/ms-rutaexpress-audit-group")).andExpect(status().isOk());
        mvc.perform(post("/api/kafka-admin/groups/mi-grupo-educativo/reset-offsets")
            .contentType("application/json")
            .content("""
                {"topic":"tutorial-particiones","strategy":"earliest"}
                """)).andExpect(status().isOk());
        mvc.perform(delete("/api/kafka-admin/groups/mi-grupo-educativo")).andExpect(status().isOk());
    }
}
