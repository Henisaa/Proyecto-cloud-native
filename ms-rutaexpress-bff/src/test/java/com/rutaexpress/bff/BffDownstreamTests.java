package com.rutaexpress.bff;

import com.rutaexpress.bff.model.dto.DashboardSummaryDto;
import com.rutaexpress.bff.model.dto.GatewayHealthDto;
import com.rutaexpress.bff.service.DefaultBffGatewayService;
import com.rutaexpress.bff.service.DownstreamException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class BffDownstreamTests {

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://catalog");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final RestClient client = builder.build();
    private final DefaultBffGatewayService gateway = new DefaultBffGatewayService(
            client, client, client, client, client,
            "", "", "http://catalog", "http://catalog", "", "", "", false, ""
    );

    @Test
    void resuelveReferenciaDeAuditoriaConBearerSinConsultarElListadoGeneral() {
        server.expect(requestTo("http://catalog/api/shipments/audit/resolve/RX-TEST"))
                .andExpect(header("Authorization", "Bearer token"))
                .andRespond(withSuccess("{\"id\":\"s-1\",\"trackingCode\":\"RX-TEST\"}", MediaType.APPLICATION_JSON));

        assertThat(gateway.resolveAuditReference("RX-TEST", "token")).isInstanceOf(Map.class);
        server.verify();
    }

    @Test
    void entregaListaDelCatalogoYConservaBearer() {
        server.expect(requestTo("http://catalog/api/catalog/services"))
                .andExpect(header("Authorization", "Bearer token"))
                .andRespond(withSuccess("{\"success\":true,\"data\":[{\"id\":1}]}", MediaType.APPLICATION_JSON));

        assertThat(gateway.fetchCatalogServices("token")).isInstanceOf(List.class);
        server.verify();
    }

    @Test
    void propaga403DelCatalogoSinDevolver200() {
        server.expect(requestTo("http://catalog/api/catalog/services"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        DownstreamException exception = assertThrows(DownstreamException.class, () -> gateway.fetchCatalogServices("token"));
        assertThat(exception.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        server.verify();
    }

    @Test
    void conservaElCuerpoDel409ConElMensajeExactoDelBackend() {
        server.expect(requestTo("http://catalog/api/shipments/s-1/status"))
                .andRespond(
                        withStatus(HttpStatus.CONFLICT)
                                .contentType(MediaType.APPLICATION_JSON)
                                .body("{\"status\":409,\"message\":\"Capacidad rechazada: cancele el envío o reintente la reserva\"}")
                );

        DownstreamException exception = assertThrows(
                DownstreamException.class,
                () -> gateway.changeShipmentStatus("s-1", "EN_BODEGA", "token")
        );

        assertThat(exception.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(exception.getBody()).contains("Capacidad rechazada: cancele el envío o reintente la reserva");
    }

    @Test
    void laListaDeEnviosCodificaLosFiltrosEnLaConsulta() {
        server.expect(request -> {
            assertThat(request.getURI().getPath()).isEqualTo("/api/shipments");
            String consulta = request.getURI().getRawQuery();
            assertThat(consulta).isNotNull();
            assertThat(consulta).contains("page=1", "size=20", "%2B").doesNotContain("+");
            assertThat(UriUtils.decode(consulta, StandardCharsets.UTF_8))
                    .contains("from=2026-10-20T10:00:00+00:00");
        }).andRespond(withSuccess("{\"content\":[],\"page\":1}", MediaType.APPLICATION_JSON));

        Map<String, String> filtros = new LinkedHashMap<>();
        filtros.put("page", "1");
        filtros.put("size", "20");
        filtros.put("from", "2026-10-20T10:00:00+00:00");

        Object respuesta = gateway.fetchShipments(filtros, "token");

        assertThat(respuesta).isInstanceOf(Map.class);
        server.verify();
    }

    @Test
    void dashboardConservaElRestoDeDatosCuandoCatalogoYAuditoriaFallanYReportesUsaLosEnvios() {
        server.expect(requestTo("http://catalog/api/shipments/summary"))
                .andRespond(withSuccess("{\"total\":3,\"byStatus\":{\"CREADO\":3}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://catalog/api/catalog/services")).andRespond(withServerError());
        server.expect(requestTo("http://catalog/api/report/kpis?range=last24h")).andRespond(withServerError());
        // Con reportes caído, sus KPIs de respaldo vuelven a pedir el resumen de envíos.
        server.expect(requestTo("http://catalog/api/shipments/summary"))
                .andRespond(withSuccess("{\"total\":3,\"byStatus\":{\"CREADO\":3}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://catalog/api/audit?page=0&size=10")).andRespond(withServerError());

        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("roles", List.of("Admin"))
                .claim("preferred_username", "admin@example.com")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(600))
                .build();

        DashboardSummaryDto dashboard = gateway.buildDashboard(jwt);

        assertThat(dashboard.shipmentsOverview()).isNotNull();
        assertThat(dashboard.shipmentsOverview().available()).isTrue();
        assertThat(dashboard.catalogOverview()).isNotNull();
        assertThat(dashboard.catalogOverview().available()).isFalse();
        assertThat(dashboard.reportOverview()).isNotNull();
        assertThat(dashboard.reportOverview().available()).isTrue();
        assertThat(dashboard.auditOverview()).isNotNull();
        assertThat(dashboard.auditOverview().available()).isFalse();
        assertThat(dashboard.notices()).hasSize(2);
        server.verify();
    }

    @Test
    void sinReportDesplegadoLosKpisSeCalculanConLosEnvios() {
        DefaultBffGatewayService sinReport = new DefaultBffGatewayService(
                client, client, client, client, client,
                "", "", "http://catalog", "", "", "", "", false, ""
        );
        server.expect(requestTo("http://catalog/api/shipments/summary"))
                .andRespond(withSuccess("{\"total\":4,\"byStatus\":{\"CREADO\":3,\"ENTREGADO\":1}}", MediaType.APPLICATION_JSON));

        Map<?, ?> kpis = (Map<?, ?>) sinReport.fetchKpis("last24h", "token");

        assertThat(kpis.get("totalShipments")).isEqualTo(4L);
        assertThat(kpis.get("shipmentsPerHour")).isEqualTo(0.17);
        server.verify();
    }

    @Test
    @SuppressWarnings("unchecked")
    void laLineaDeTiempoUneRabbitMqYKafkaYToleraQueAuditEsteApagado() {
        server.expect(requestTo("http://catalog/api/shipments/s-1/audit")).andRespond(
                withSuccess(
                        "[{\"eventType\":\"shipment.status.changed\",\"routingKey\":\"shipment.status.ACEPTADO\",\"detail\":\"estado=ACEPTADO actor=ana@rutaexpress.cl\",\"occurredAt\":\"2026-10-20T10:00:00Z\"}]",
                        MediaType.APPLICATION_JSON
                )
        );
        server.expect(requestTo("http://catalog/api/audit/entidad/s-1")).andRespond(withServerError());

        Map<String, Object> linea = (Map<String, Object>) gateway.fetchShipmentTimeline("s-1", "token");

        assertThat(linea.get("kafkaAvailable")).isEqualTo(false);
        List<?> eventos = (List<?>) linea.get("events");
        assertThat(eventos).hasSize(1);
        assertThat(((Map<?, ?>) eventos.get(0)).get("actor")).isEqualTo("ana@rutaexpress.cl");
    }

    @Test
    void elEstadoOmiteLosServiciosSinUrlYNoInformaAzureSinSeguridad() {
        DefaultBffGatewayService sinDesplegar = new DefaultBffGatewayService(
                client, client, client, client, client,
                "", "", "", "", "", "", "", false, ""
        );

        GatewayHealthDto estado = sinDesplegar.getStatus();

        assertThat(estado.azureIdaasConfigured()).isFalse();
        assertThat(estado.services()).isEmpty();
    }

    @Test
    void perfilNormalizaAliasYNoInventaClienteParaUnUsuarioSinRoles() {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none")
                .claim("roles", List.of("Operador del dominio", "Cliente del dominio", "INVENTADO"))
                .build();

        assertThat(gateway.getUserProfile(jwt).roles()).containsExactly("DESPACHADOR", "CLIENTE");
        assertThat(gateway.getUserProfile(null).roles()).isEmpty();
        assertThrows(AccessDeniedException.class, () -> gateway.buildDashboard(null));
    }

    @Test
    void dashboardDeAuditorNoConsultaElResumenDeEnvios() {
        server.expect(requestTo("http://catalog/api/audit?page=0&size=10"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none")
                .claim("roles", List.of("Auditor"))
                .build();

        DashboardSummaryDto dashboard = gateway.buildDashboard(jwt);

        assertThat(dashboard.shipmentsOverview()).isNull();
        assertThat(dashboard.auditOverview()).isNotNull();
        assertThat(dashboard.auditOverview().available()).isTrue();
        server.verify();
    }
}
