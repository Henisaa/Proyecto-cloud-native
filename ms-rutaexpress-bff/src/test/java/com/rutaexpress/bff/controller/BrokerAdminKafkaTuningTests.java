package com.rutaexpress.bff.controller;

import com.rutaexpress.bff.service.MqAdminCliente;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class BrokerAdminKafkaTuningTests {

    private Jwt sampleJwt() {
        return Jwt.withTokenValue("test-jwt-token")
                .header("alg", "none")
                .claim("roles", List.of("Admin"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
    }

    @Test
    @SuppressWarnings("unchecked")
    void brokerAdminControllerReenviaEndpointsDeTuningYSustainedHaciaKafkaAdmin() throws Exception {
        List<String> seenPaths = new ArrayList<>();
        List<String> seenAuths = new ArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String query = ex.getRequestURI().getRawQuery();
            String path = ex.getRequestURI().getPath();
            seenPaths.add(path + (query != null ? "?" + query : ""));
            seenAuths.add(ex.getRequestHeaders().getFirst("Authorization"));

            int code;
            String contentType;
            String body;
            if ("/api/test/health".equals(path)) {
                code = 200;
                contentType = "text/plain";
                body = "✓ Load Test Controller está corriendo en puerto 8080";
            } else if ("/api/test/start".equals(path) && query != null && query.contains("topic=invalido")) {
                code = 400;
                contentType = "application/json";
                body = "{\"error\":\"Tópico inválido\"}";
            } else if ("/api/kafka-admin/topics".equals(path) && "POST".equals(ex.getRequestMethod())) {
                code = 201;
                contentType = "application/json";
                body = "{\"name\":\"rutaexpress.demo.ep5\"}";
            } else if ("/api/kafka-admin/topics/shipments.events".equals(path)
                    && "DELETE".equals(ex.getRequestMethod())
                    && (query == null || !query.contains("force=true"))) {
                code = 409;
                contentType = "application/problem+json";
                body = "{\"status\":409,\"detail\":\"Tópico protegido\"}";
            } else {
                code = 200;
                contentType = "application/json";
                body = "{\"topic\":\"sensor-topic\",\"lastCount\":100}";
            }

            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", contentType);
            ex.sendResponseHeaders(code, bytes.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            BrokerAdminController controller = new BrokerAdminController(mock(MqAdminCliente.class), "http://127.0.0.1:" + port);
            Jwt jwt = sampleJwt();

            Map<String, Object> health = (Map<String, Object>) controller.tuningHealth(jwt);
            assertThat(health.get("status")).isEqualTo("UP");
            assertThat(health.get("message").toString()).contains("Load Test Controller");

            Object status = controller.tuningStatus(jwt);
            assertThat(status).isInstanceOf(Map.class);

            Object load = controller.ejecutarPruebaCarga(250, "sensor-topic", jwt);
            assertThat(load).isInstanceOf(Map.class);

            Object sustained = controller.ejecutarCargaSostenida(100, 5, "tutorial-particiones", jwt);
            assertThat(sustained).isInstanceOf(Map.class);

            Object init = controller.initTuningTopics(jwt);
            assertThat(init).isInstanceOf(Map.class);

            ResponseEntity<String> created = controller.crearTopicoKafka(Map.of("name", "rutaexpress.demo.ep5"), jwt);
            assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

            ResponseEntity<String> conflict = controller.eliminarTopicoKafka("shipments.events", false, jwt);
            assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

            ResponseEntity<String> deleted = controller.eliminarTopicoKafka("rutaexpress.demo.ep5", false, jwt);
            assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.OK);

            assertThat(controller.actualizarParticionesKafka("rutaexpress.demo.ep5", Map.of("partitions", 6), jwt).getStatusCode())
                    .isEqualTo(HttpStatus.OK);
            assertThat(controller.actualizarRetencionKafka("rutaexpress.demo.ep5", Map.of("retentionMs", 300000), jwt).getStatusCode())
                    .isEqualTo(HttpStatus.OK);
            assertThat(controller.actualizarConfigsKafka("rutaexpress.demo.ep5", Map.of("configs", Map.of("retention.ms", "300000")), jwt).getStatusCode())
                    .isEqualTo(HttpStatus.OK);
            assertThat(controller.eliminarConfigKafka("rutaexpress.demo.ep5", "retention.ms", jwt).getStatusCode())
                    .isEqualTo(HttpStatus.OK);
            assertThat(controller.gruposKafka(jwt).getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(controller.grupoKafka("ms-rutaexpress-audit-group", jwt).getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(controller.resetearOffsetsGrupoKafka("mi-grupo-educativo", Map.of("topic", "tutorial-particiones", "strategy", "earliest"), jwt).getStatusCode())
                    .isEqualTo(HttpStatus.OK);
            assertThat(controller.eliminarGrupoKafka("mi-grupo-educativo", false, jwt).getStatusCode())
                    .isEqualTo(HttpStatus.OK);

            assertThatThrownBy(() -> controller.ejecutarPruebaCarga(10, "invalido", jwt))
                    .isInstanceOf(ResponseStatusException.class)
                    .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));

            assertThat(seenPaths).contains(
                    "/api/test/health",
                    "/api/test/status",
                    "/api/test/start?count=250&topic=sensor-topic",
                    "/api/test/sustained?messagesPerSecond=100&seconds=5&topic=tutorial-particiones",
                    "/api/kafka/tuning/init"
            );
            assertThat(seenAuths).allMatch("Bearer test-jwt-token"::equals);
        } finally {
            server.stop(0);
        }

        // Con servidor detenido, responde 503 SERVICE_UNAVAILABLE
        BrokerAdminController downController = new BrokerAdminController(
                mock(MqAdminCliente.class),
                "http://127.0.0.1:" + server.getAddress().getPort()
        );
        assertThatThrownBy(() -> downController.tuningHealth(null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> downController.ejecutarPruebaCarga(10, null, null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
