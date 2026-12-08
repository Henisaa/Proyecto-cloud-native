package com.rutaexpress.shipments;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@WithMockUser(roles = "DESPACHADOR")
class EnvioControladorTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void jsonInvalidoRespondeProblemDetailSinExponerExcepciones() throws Exception {
        mockMvc.perform(post("/api/shipments").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.instance").value("/api/shipments"))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    private String crearEnvio() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("serviceId", 1);
        body.put("zone", "URBAN_CENTER");
        body.put("packagesCount", 1);
        body.put("weightKg", 2.5);
        body.put("volumeM3", 0.02);
        body.put("recipientName", "Ana Pérez");
        body.put("recipientEmail", "ana@example.com");
        body.put("originAddress", "Av. Siempre Viva 123");
        body.put("destinationAddress", "Calle Falsa 456");

        MvcResult respuesta = mockMvc.perform(
                post("/api/shipments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))
        ).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREADO"))
                .andReturn();

        JsonNode json = objectMapper.readTree(respuesta.getResponse().getContentAsString());
        return json.path("id").asText();
    }

    @Test
    void crearEnvioYRecorrerElFlujoCompletoDeEstados() throws Exception {
        String id = crearEnvio();

        mockMvc.perform(
                put("/api/shipments/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"ACEPTADO"}""")
        ).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACEPTADO"));

        mockMvc.perform(
                put("/api/shipments/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"EN_BODEGA"}""")
        ).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("EN_BODEGA"));

        mockMvc.perform(
                put("/api/shipments/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"EN_RUTA"}""")
        ).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("EN_RUTA"));

        mockMvc.perform(
                put("/api/shipments/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"ENTREGADO"}""")
        ).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ENTREGADO"));
    }

    @Test
    void noSePuedePasarAEnRutaSinAceptar() throws Exception {
        String id = crearEnvio();

        mockMvc.perform(
                put("/api/shipments/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"EN_RUTA"}""")
        ).andExpect(status().isConflict());
    }

    @Test
    void listarEnviosPorEstado() throws Exception {
        crearEnvio();

        mockMvc.perform(get("/api/shipments").param("status", "CREADO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void estadoInvalidoDevuelve400() throws Exception {
        String id = crearEnvio();

        mockMvc.perform(
                put("/api/shipments/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"VOLANDO"}""")
        ).andExpect(status().isBadRequest());
    }

    @Test
    void envioInexistenteDevuelve404() throws Exception {
        mockMvc.perform(get("/api/shipments/no-existe")).andExpect(status().isNotFound());
    }

    private String cuerpoCon(Map<String, Object> cambios) throws Exception {
        Map<String, Object> base = new LinkedHashMap<>();
        base.put("serviceId", 1);
        base.put("zone", "URBAN_CENTER");
        base.put("packagesCount", 1);
        base.put("weightKg", 2.5);
        base.put("volumeM3", 0.02);
        base.put("recipientName", "Ana Pérez");
        base.put("originAddress", "Origen 1");
        base.put("destinationAddress", "Destino 2");
        base.putAll(cambios);
        return objectMapper.writeValueAsString(base);
    }

    private ResultActions crearConCuerpo(String cuerpo) throws Exception {
        return mockMvc.perform(
                post("/api/shipments").contentType(MediaType.APPLICATION_JSON).content(cuerpo)
        );
    }

    @Test
    void unaZonaFueraDelCatalogoDevuelve400() throws Exception {
        crearConCuerpo(cuerpoCon(Map.of("zone", "MARTE"))).andExpect(status().isBadRequest());
    }

    @Test
    void masDe99999PaquetesDevuelve400() throws Exception {
        crearConCuerpo(cuerpoCon(Map.of("packagesCount", 100_000))).andExpect(status().isBadRequest());
    }

    @Test
    void unNombreMasLargoQueLaColumnaDevuelve400YNoUn500DeLaBase() throws Exception {
        crearConCuerpo(cuerpoCon(Map.of("recipientName", "x".repeat(121))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.recipientName").exists());
    }

    @Test
    void unPrecioNegativoDevuelve400() throws Exception {
        crearConCuerpo(cuerpoCon(Map.of("price", -1))).andExpect(status().isBadRequest());
    }

    @Test
    void unJsonMalFormadoDevuelve400() throws Exception {
        crearConCuerpo("{ esto no es json").andExpect(status().isBadRequest());
    }

    @Test
    void unParametroConTipoInvalidoDevuelve400() throws Exception {
        mockMvc.perform(get("/api/shipments").param("page", "abc")).andExpect(status().isBadRequest());
    }

    @Test
    void unCorreoVacioSeGuardaComoNulo() throws Exception {
        crearConCuerpo(cuerpoCon(Map.of("recipientEmail", "")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recipientEmail").doesNotExist());
    }

    @Test
    void laRespuestaIncluyeLasTransicionesPermitidas() throws Exception {
        crearConCuerpo(cuerpoCon(Map.of()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.allowedTransitions[0]").value("ACEPTADO"));
    }

    @Test
    void elResumenDevuelveLosConteos() throws Exception {
        crearEnvio();
        mockMvc.perform(get("/api/shipments/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.byStatus.CREADO").exists());
    }

    @Test
    void elTamanoDePaginaSeLimitaA100() throws Exception {
        mockMvc.perform(get("/api/shipments").param("size", "5000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));
    }
}
