package com.rutaexpress.bff.controller;

import com.rutaexpress.bff.config.AudienceValidator;
import com.rutaexpress.bff.config.AzureJwtAuthenticationConverter;
import com.rutaexpress.bff.config.SecurityConfig;
import com.rutaexpress.bff.service.BffGatewayService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BffController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "app.security.enabled=true")
class BffControllerSecurityTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BffGatewayService bffService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void peticionSinAutenticacionAApiBffEsRechazadaCon401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/bff/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    @Test
    @WithMockUser(username = "cliente@correo.cl", roles = "CLIENTE")
    void usuarioConRolClienteNoPuedeAccederAReportesYRecibe403Forbidden() throws Exception {
        mockMvc.perform(get("/api/bff/report/kpis"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @Test
    void prometheusRequiereAutenticacion() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "despachador@rutaexpress.cl", roles = "DESPACHADOR")
    void prometheusQuedaReservadoAAdmin() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@rutaexpress.cl", roles = "ADMIN")
    void usuarioConRolAdminPuedeSolicitarKpisDeReporteria() throws Exception {
        when(bffService.fetchKpis("last24h", "")).thenReturn(Map.of("totalShipments", 150));

        mockMvc.perform(get("/api/bff/report/kpis"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "auditor@rutaexpress.cl", roles = "AUDITOR")
    void usuarioConRolAuditorPuedeSolicitarTimelineDeAuditoria() throws Exception {
        when(bffService.fetchTimeline("ENV-123", "")).thenReturn(List.of());

        mockMvc.perform(get("/api/bff/audit/timeline/ENV-123"))
                .andExpect(status().isOk());
    }

    @Test
    void audienceValidatorAceptaAudienceCorrectoYRechazaAudienceIncorrecto() {
        String expected = "api://f3136620-804c-4b15-b22d-b6fad957937e";
        AudienceValidator validator = new AudienceValidator(expected);

        Jwt validJwtWithPrefix = Jwt.withTokenValue("mock-valid-prefix")
                .header("alg", "RS256")
                .claim("aud", List.of("api://f3136620-804c-4b15-b22d-b6fad957937e"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();

        Jwt validJwtClientOnly = Jwt.withTokenValue("mock-valid-client")
                .header("alg", "RS256")
                .claim("aud", List.of("f3136620-804c-4b15-b22d-b6fad957937e"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();

        Jwt invalidJwt = Jwt.withTokenValue("mock-invalid")
                .header("alg", "RS256")
                .claim("aud", List.of("api://otro-servicio-ajeno"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();

        assertFalse(validator.validate(validJwtWithPrefix).hasErrors(), "El token válido con api:// debe pasar sin errores");
        assertFalse(validator.validate(validJwtClientOnly).hasErrors(), "El token válido sin api:// debe pasar sin errores");
        assertTrue(validator.validate(invalidJwt).hasErrors(), "El token con audience incorrecto debe fallar");
    }

    @Test
    void azureJwtAuthenticationConverterMapeaRolesDeAzureAdAGrantedAuthoritiesConPrefijoRole() {
        AzureJwtAuthenticationConverter converter = new AzureJwtAuthenticationConverter();

        Jwt jwt = Jwt.withTokenValue("mock-token")
                .header("alg", "RS256")
                .claim("preferred_username", "admin@rutaexpress.cl")
                .claim("roles", List.of("Admin", "Despachador"))
                .claim("scp", "read:orders write:orders")
                .build();

        AbstractAuthenticationToken auth = converter.convert(jwt);

        Set<String> authorityNames = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());

        assertTrue(authorityNames.contains("ROLE_ADMIN"), "Debe contener ROLE_ADMIN");
        assertTrue(authorityNames.contains("ROLE_DESPACHADOR"), "Debe contener ROLE_DESPACHADOR");
        assertTrue(authorityNames.contains("SCOPE_read:orders"), "Debe contener SCOPE_read:orders");
        assertTrue(authorityNames.contains("SCOPE_write:orders"), "Debe contener SCOPE_write:orders");
        assertEquals("admin@rutaexpress.cl", auth.getName());
    }

    @Test
    @WithMockUser(roles = "AUDITOR")
    void auditorNoTieneAccesoAlListadoDetalleNiResumenDeEnvios() throws Exception {
        for (String path : List.of("/api/bff/shipments", "/api/bff/shipments/summary", "/api/bff/shipments/s-1")) {
            mockMvc.perform(get(path)).andExpect(status().isForbidden());
        }
    }

    @Test
    @WithMockUser(roles = "DESPACHADOR")
    void despachadorNoConsultaTimelines() throws Exception {
        for (String path : List.of("/api/bff/audit/timeline/s-1", "/api/bff/shipments/s-1/timeline")) {
            mockMvc.perform(get(path)).andExpect(status().isForbidden());
        }
    }

    @Test
    @WithMockUser(roles = "INVENTADO")
    void rolDesconocidoNoObtieneDashboardNiFuncionesDeNegocio() throws Exception {
        for (String path : List.of("/api/bff/dashboard", "/api/bff/shipments", "/api/bff/catalog/services")) {
            mockMvc.perform(get(path)).andExpect(status().isForbidden());
        }
    }

    @Test
    void soloLosRolesDocumentadosGeneranAutoridadesYLosScopesNoSonRoles() {
        Jwt jwt = Jwt.withTokenValue("aliases").header("alg", "RS256")
                .claim("roles", List.of("role_operador del dominio", "Cliente del dominio", "AUDITOR", "INVENTADO"))
                .claim("scp", "ADMIN access_as_user")
                .build();

        Set<String> authorities = new AzureJwtAuthenticationConverter().convert(jwt).getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());

        assertEquals(
                Set.of("ROLE_DESPACHADOR", "ROLE_CLIENTE", "ROLE_AUDITOR", "SCOPE_ADMIN", "SCOPE_access_as_user"),
                authorities
        );
    }
}
