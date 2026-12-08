package com.rutaexpress.bff.controller;

import com.rutaexpress.bff.service.MqAdminCliente;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriBuilder;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Administración (solo ADMIN). Responde en /api/bff/admin (y subrutas) y también en /api/admin, la ruta que usa el frontend
 * y que exige la guía en el API Gateway: funciona con o sin reescritura de ruta en el Gateway y en modo local.
 */
@RestController
@RequestMapping({"/api/bff/admin", "/api/admin"})
@PreAuthorize("hasRole('ADMIN')")
public class BrokerAdminController {

    private static final Set<String> MQ_RESOURCES = Set.of("cluster", "queues", "alerts", "metrics", "exchanges", "bindings", "policies");
    private static final Set<String> KAFKA_RESOURCES = Set.of("cluster", "topics", "messages", "health");

    private final MqAdminCliente mqAdmin;
    private final RestClient kafka;
    private final RestClient kafkaLoadTest;

    public BrokerAdminController(
            MqAdminCliente mqAdmin,
            @Value("${rutaexpress.services.kafka-admin-url}") String kafkaUrl
    ) {
        this.mqAdmin = mqAdmin;
        boolean hasKafka = kafkaUrl != null && !kafkaUrl.isBlank();
        this.kafka = hasKafka ? client(kafkaUrl, Duration.ofSeconds(15)) : null;
        this.kafkaLoadTest = hasKafka ? client(kafkaUrl, Duration.ofSeconds(180)) : null;
    }

    private RestClient client(String url, Duration readTimeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
        );
        factory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .baseUrl(url)
                .requestFactory(factory)
                .build();
    }

    @GetMapping("/mq/{resource}")
    public ResponseEntity<String> mq(@PathVariable("resource") String resource, @AuthenticationPrincipal Jwt jwt) {
        requireResource(resource, MQ_RESOURCES);
        return mqAdmin.enviar(HttpMethod.GET, "/api/mq-admin/" + resource, tokenOf(jwt), null);
    }

    @PostMapping("/mq/queues")
    public ResponseEntity<String> crearCola(@RequestBody Object body, @AuthenticationPrincipal Jwt jwt) {
        return mqAdmin.enviar(HttpMethod.POST, "/api/mq-admin/queues", tokenOf(jwt), body);
    }

    @DeleteMapping("/mq/queues/{name}")
    public ResponseEntity<String> eliminarCola(
            @PathVariable("name") String name,
            @RequestParam(value = "force", defaultValue = "false") boolean force,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return mqAdmin.enviar(
                HttpMethod.DELETE,
                "/api/mq-admin/queues/{name}?force={force}",
                tokenOf(jwt),
                null,
                name,
                force
        );
    }

    @PostMapping("/mq/exchanges")
    public ResponseEntity<String> crearExchange(@RequestBody Object body, @AuthenticationPrincipal Jwt jwt) {
        return mqAdmin.enviar(HttpMethod.POST, "/api/mq-admin/exchanges", tokenOf(jwt), body);
    }

    @DeleteMapping("/mq/exchanges/{name}")
    public ResponseEntity<String> eliminarExchange(
            @PathVariable("name") String name,
            @RequestParam(value = "force", defaultValue = "false") boolean force,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return mqAdmin.enviar(
                HttpMethod.DELETE,
                "/api/mq-admin/exchanges/{name}?force={force}",
                tokenOf(jwt),
                null,
                name,
                force
        );
    }

    @PostMapping("/mq/bindings")
    public ResponseEntity<String> crearEnlace(@RequestBody Object body, @AuthenticationPrincipal Jwt jwt) {
        return mqAdmin.enviar(HttpMethod.POST, "/api/mq-admin/bindings", tokenOf(jwt), body);
    }

    @DeleteMapping("/mq/bindings")
    public ResponseEntity<String> eliminarEnlace(
            @RequestParam("source") String source,
            @RequestParam("destination") String destination,
            @RequestParam(value = "destinationType", defaultValue = "queue") String destinationType,
            @RequestParam(value = "routingKey", defaultValue = "") String routingKey,
            @RequestParam(value = "force", defaultValue = "false") boolean force,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return mqAdmin.enviar(
                HttpMethod.DELETE,
                "/api/mq-admin/bindings?source={source}&destination={destination}&destinationType={destinationType}&routingKey={routingKey}&force={force}",
                tokenOf(jwt),
                null,
                source,
                destination,
                destinationType,
                routingKey,
                force
        );
    }

    @PostMapping("/mq/topology")
    public ResponseEntity<String> reconciliarTopologia(@AuthenticationPrincipal Jwt jwt) {
        return mqAdmin.enviar(HttpMethod.POST, "/api/mq-admin/topology", tokenOf(jwt), null);
    }

    @PutMapping("/mq/retention")
    public ResponseEntity<String> actualizarRetencion(@RequestBody Object body, @AuthenticationPrincipal Jwt jwt) {
        return mqAdmin.enviar(HttpMethod.PUT, "/api/mq-admin/retention", tokenOf(jwt), body);
    }

    @PostMapping("/mq/exchanges/{name}/messages")
    public ResponseEntity<String> publicarMensaje(
            @PathVariable("name") String name,
            @RequestBody Object body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return mqAdmin.enviar(
                HttpMethod.POST,
                "/api/mq-admin/exchanges/{name}/messages",
                tokenOf(jwt),
                body,
                name
        );
    }

    @GetMapping("/kafka/{resource}")
    public Object kafka(@PathVariable String resource, @AuthenticationPrincipal Jwt jwt) {
        requireResource(resource, KAFKA_RESOURCES);
        if ("messages".equals(resource)) {
            return get(kafkaDisponible(), "/api/kafka/messages", jwt);
        } else if ("health".equals(resource)) {
            try {
                String res = kafkaDisponible().get().uri("/api/kafka/health")
                        .headers(h -> {
                            if (jwt != null) {
                                h.setBearerAuth(jwt.getTokenValue());
                            }
                        })
                        .retrieve()
                        .body(String.class);
                return res != null ? res : "";
            } catch (Exception ex) {
                return Map.of("status", "DOWN", "error", ex.getMessage() != null ? ex.getMessage() : "Unavailable");
            }
        } else {
            return get(kafkaDisponible(), "/api/kafka-admin/" + resource, jwt);
        }
    }

    @GetMapping("/kafka/topics/{name}")
    public Object topic(@PathVariable("name") String name, @AuthenticationPrincipal Jwt jwt) {
        return get(kafkaDisponible(), "/api/kafka-admin/topics/{name}", jwt, name);
    }

    @PostMapping("/kafka/topics")
    public ResponseEntity<String> crearTopicoKafka(@RequestBody Object body, @AuthenticationPrincipal Jwt jwt) {
        return enviarKafka(HttpMethod.POST, "/api/kafka-admin/topics", jwt, body);
    }

    @DeleteMapping("/kafka/topics/{name}")
    public ResponseEntity<String> eliminarTopicoKafka(
            @PathVariable("name") String name,
            @RequestParam(value = "force", defaultValue = "false") boolean force,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return enviarKafka(
                HttpMethod.DELETE,
                "/api/kafka-admin/topics/{name}?force={force}",
                jwt,
                null,
                name,
                force
        );
    }

    @PutMapping("/kafka/topics/{name}/partitions")
    public ResponseEntity<String> actualizarParticionesKafka(
            @PathVariable("name") String name,
            @RequestBody Object body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return enviarKafka(
                HttpMethod.PUT,
                "/api/kafka-admin/topics/{name}/partitions",
                jwt,
                body,
                name
        );
    }

    @PutMapping("/kafka/topics/{name}/retention")
    public ResponseEntity<String> actualizarRetencionKafka(
            @PathVariable("name") String name,
            @RequestBody Object body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return enviarKafka(
                HttpMethod.PUT,
                "/api/kafka-admin/topics/{name}/retention",
                jwt,
                body,
                name
        );
    }

    @PutMapping("/kafka/topics/{name}/configs")
    public ResponseEntity<String> actualizarConfigsKafka(
            @PathVariable("name") String name,
            @RequestBody Object body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return enviarKafka(
                HttpMethod.PUT,
                "/api/kafka-admin/topics/{name}/configs",
                jwt,
                body,
                name
        );
    }

    @DeleteMapping("/kafka/topics/{name}/configs/{configKey}")
    public ResponseEntity<String> eliminarConfigKafka(
            @PathVariable("name") String name,
            @PathVariable("configKey") String configKey,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return enviarKafka(
                HttpMethod.DELETE,
                "/api/kafka-admin/topics/{name}/configs/{configKey}",
                jwt,
                null,
                name,
                configKey
        );
    }

    @GetMapping("/kafka/groups")
    public ResponseEntity<String> gruposKafka(@AuthenticationPrincipal Jwt jwt) {
        return enviarKafka(HttpMethod.GET, "/api/kafka-admin/groups", jwt, null);
    }

    @GetMapping("/kafka/groups/{group}")
    public ResponseEntity<String> grupoKafka(@PathVariable("group") String group, @AuthenticationPrincipal Jwt jwt) {
        return enviarKafka(HttpMethod.GET, "/api/kafka-admin/groups/{group}", jwt, null, group);
    }

    @GetMapping("/kafka/groups/{group}/lag")
    public Object lag(@PathVariable("group") String group, @AuthenticationPrincipal Jwt jwt) {
        return get(kafkaDisponible(), "/api/kafka-admin/groups/{group}/lag", jwt, group);
    }

    @PostMapping("/kafka/groups/{group}/reset-offsets")
    public ResponseEntity<String> resetearOffsetsGrupoKafka(
            @PathVariable("group") String group,
            @RequestBody Object body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return enviarKafka(
                HttpMethod.POST,
                "/api/kafka-admin/groups/{group}/reset-offsets",
                jwt,
                body,
                group
        );
    }

    @DeleteMapping("/kafka/groups/{group}")
    public ResponseEntity<String> eliminarGrupoKafka(
            @PathVariable("group") String group,
            @RequestParam(value = "force", defaultValue = "false") boolean force,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return enviarKafka(
                HttpMethod.DELETE,
                "/api/kafka-admin/groups/{group}?force={force}",
                jwt,
                null,
                group,
                force
        );
    }

    @GetMapping("/kafka/streams/state")
    public Object streamsState(@AuthenticationPrincipal Jwt jwt) {
        return get(kafkaDisponible(), "/api/kafka/streams/state", jwt);
    }

    @PostMapping("/kafka/streams/simulate")
    public Object simulateStreamsPost(
            @RequestParam(value = "scenario", required = false) String scenario,
            @RequestBody(required = false) Map<String, Object> body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        try {
            RestClient.RequestBodySpec req = kafkaDisponible().post()
                    .uri(uri -> {
                        UriBuilder b = uri.path("/api/kafka/streams/simulate");
                        if (scenario != null && !scenario.isBlank()) {
                            b.queryParam("scenario", scenario);
                        }
                        return b.build();
                    })
                    .headers(h -> {
                        if (jwt != null) {
                            h.setBearerAuth(jwt.getTokenValue());
                        }
                    });
            if (body != null) {
                req.contentType(MediaType.APPLICATION_JSON).body(body);
            }
            Object res = req.retrieve().body(Object.class);
            return res != null ? res : Map.of();
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo simular evento en Kafka Streams: " + e.getMessage(),
                    e
            );
        }
    }

    @GetMapping("/kafka/streams/simulate")
    public Object simulateStreamsGet(
            @RequestParam(value = "scenario", defaultValue = "rafaga") String scenario,
            @AuthenticationPrincipal Jwt jwt
    ) {
        try {
            Object res = kafkaDisponible().get()
                    .uri(uri -> uri.path("/api/kafka/streams/simulate").queryParam("scenario", scenario).build())
                    .headers(h -> {
                        if (jwt != null) {
                            h.setBearerAuth(jwt.getTokenValue());
                        }
                    })
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : Map.of();
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo simular escenario en Kafka Streams: " + e.getMessage(),
                    e
            );
        }
    }

    @PostMapping("/kafka/send")
    public Map<String, Object> sendKafkaPost(
            @RequestParam("message") String message,
            @RequestParam(value = "key", required = false) String key,
            @AuthenticationPrincipal Jwt jwt
    ) {
        String respuesta;
        try {
            String res = kafkaDisponible().post()
                    .uri(uri -> {
                        UriBuilder b = uri.path("/api/kafka/send").queryParam("message", message);
                        if (key != null && !key.isBlank()) {
                            b.queryParam("key", key);
                        }
                        return b.build();
                    })
                    .headers(h -> {
                        if (jwt != null) {
                            h.setBearerAuth(jwt.getTokenValue());
                        }
                    })
                    .retrieve()
                    .body(String.class);
            respuesta = res != null ? res : "";
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo enviar mensaje a Kafka: " + e.getMessage(),
                    e
            );
        }
        return Map.of("success", true, "message", respuesta);
    }

    @GetMapping("/kafka/send")
    public Map<String, Object> sendKafkaGet(
            @RequestParam("message") String message,
            @RequestParam(value = "key", required = false) String key,
            @AuthenticationPrincipal Jwt jwt
    ) {
        String respuesta;
        try {
            String res = kafkaDisponible().get()
                    .uri(uri -> {
                        UriBuilder b = uri.path("/api/kafka/send").queryParam("message", message);
                        if (key != null && !key.isBlank()) {
                            b.queryParam("key", key);
                        }
                        return b.build();
                    })
                    .headers(h -> {
                        if (jwt != null) {
                            h.setBearerAuth(jwt.getTokenValue());
                        }
                    })
                    .retrieve()
                    .body(String.class);
            respuesta = res != null ? res : "";
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo enviar mensaje a Kafka: " + e.getMessage(),
                    e
            );
        }
        return Map.of("success", true, "message", respuesta);
    }

    @PostMapping("/kafka/topology")
    public Object reconciliarKafkaTopology(@AuthenticationPrincipal Jwt jwt) {
        try {
            Object res = kafkaDisponible().post().uri("/api/kafka-admin/topology")
                    .headers(h -> {
                        if (jwt != null) {
                            h.setBearerAuth(jwt.getTokenValue());
                        }
                    })
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : List.of();
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo reconciliar topología de Kafka: " + e.getMessage(),
                    e
            );
        }
    }

    @GetMapping("/kafka/tuning/health")
    public Object tuningHealth(@AuthenticationPrincipal Jwt jwt) {
        try {
            String message = kafkaDisponible().get().uri("/api/test/health")
                    .headers(h -> {
                        if (jwt != null) {
                            h.setBearerAuth(jwt.getTokenValue());
                        }
                    })
                    .retrieve()
                    .body(String.class);
            return Map.of("status", "UP", "message", message != null ? message : "");
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo verificar salud de tuning Kafka: " + ex.getMessage(),
                    ex
            );
        }
    }

    @GetMapping("/kafka/tuning/status")
    public Object tuningStatus(@AuthenticationPrincipal Jwt jwt) {
        return get(kafkaDisponible(), "/api/test/status", jwt);
    }

    @PostMapping("/kafka/tuning/load-test")
    public Object ejecutarPruebaCarga(
            @RequestParam(value = "count", defaultValue = "10000") int count,
            @RequestParam(value = "topic", required = false) String topic,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return postKafkaTuning(kafkaLoadTestDisponible(), "No se pudo ejecutar prueba de carga Kafka", jwt, uri -> {
            UriBuilder b = uri.path("/api/test/start").queryParam("count", count);
            if (topic != null && !topic.isBlank()) {
                b.queryParam("topic", topic);
            }
            return b.build();
        });
    }

    @PostMapping("/kafka/tuning/sustained")
    public Object ejecutarCargaSostenida(
            @RequestParam(value = "messagesPerSecond", defaultValue = "1000") int messagesPerSecond,
            @RequestParam(value = "seconds", defaultValue = "60") int seconds,
            @RequestParam(value = "topic", required = false) String topic,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return postKafkaTuning("No se pudo iniciar carga sostenida en Kafka", jwt, uri -> {
            UriBuilder b = uri.path("/api/test/sustained")
                    .queryParam("messagesPerSecond", messagesPerSecond)
                    .queryParam("seconds", seconds);
            if (topic != null && !topic.isBlank()) {
                b.queryParam("topic", topic);
            }
            return b.build();
        });
    }

    @PostMapping("/kafka/tuning/init")
    public Object initTuningTopics(@AuthenticationPrincipal Jwt jwt) {
        return postKafkaTuning(
                "No se pudieron inicializar tópicos de tuning/errores",
                jwt,
                uri -> uri.path("/api/kafka/tuning/init").build()
        );
    }

    private Object postKafkaTuning(
            String errorPrefix,
            Jwt jwt,
            Function<UriBuilder, URI> uriFn
    ) {
        return postKafkaTuning(kafkaDisponible(), errorPrefix, jwt, uriFn);
    }

    private Object postKafkaTuning(
            RestClient client,
            String errorPrefix,
            Jwt jwt,
            Function<UriBuilder, URI> uriFn
    ) {
        try {
            Object res = client.post()
                    .uri(uriFn)
                    .headers(h -> {
                        if (jwt != null) {
                            h.setBearerAuth(jwt.getTokenValue());
                        }
                    })
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : Map.of();
        } catch (ResponseStatusException e) {
            throw e;
        } catch (RestClientResponseException e) {
            throw new ResponseStatusException(e.getStatusCode(), errorPrefix + ": " + e.getMessage(), e);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, errorPrefix + ": " + e.getMessage(), e);
        }
    }

    @GetMapping("/kafka/errors/state")
    public Object errorHandlingState(@AuthenticationPrincipal Jwt jwt) {
        return get(kafkaDisponible(), "/api/kafka/errors/state", jwt);
    }

    @PostMapping("/kafka/errors/simulate")
    public Object simulateErrorScenario(
            @RequestParam(value = "scenario", required = false) String scenario,
            @RequestBody(required = false) Map<String, Object> body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        try {
            RestClient.RequestBodySpec req = kafkaDisponible().post()
                    .uri(uri -> {
                        UriBuilder b = uri.path("/api/kafka/errors/simulate");
                        if (scenario != null && !scenario.isBlank()) {
                            b.queryParam("scenario", scenario);
                        }
                        return b.build();
                    })
                    .headers(h -> {
                        if (jwt != null) {
                            h.setBearerAuth(jwt.getTokenValue());
                        }
                    });
            if (body != null) {
                req.contentType(MediaType.APPLICATION_JSON).body(body);
            }
            Object res = req.retrieve().body(Object.class);
            return res != null ? res : Map.of();
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo simular escenario de error en Kafka: " + e.getMessage(),
                    e
            );
        }
    }

    @GetMapping("/kafka/dlt")
    public Object listDlt(@AuthenticationPrincipal Jwt jwt) {
        return get(kafkaDisponible(), "/api/kafka/dlt", jwt);
    }

    @PostMapping("/kafka/dlt/reprocess")
    public Object reprocessDlt(
            @RequestParam(value = "dltId", required = false) String dltId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        try {
            Object res = kafkaDisponible().post()
                    .uri(uri -> {
                        UriBuilder b = uri.path("/api/kafka/dlt/reprocess");
                        if (dltId != null && !dltId.isBlank()) {
                            b.queryParam("dltId", dltId);
                        }
                        return b.build();
                    })
                    .headers(h -> {
                        if (jwt != null) {
                            h.setBearerAuth(jwt.getTokenValue());
                        }
                    })
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : Map.of();
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo reprocesar DLT de Kafka: " + e.getMessage(),
                    e
            );
        }
    }

    private RestClient kafkaDisponible() {
        if (kafka == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Administrador de Kafka no desplegado");
        }
        return kafka;
    }

    private RestClient kafkaLoadTestDisponible() {
        if (kafkaLoadTest == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Administrador de Kafka no desplegado");
        }
        return kafkaLoadTest;
    }

    private ResponseEntity<String> enviarKafka(
            HttpMethod method,
            String path,
            Jwt jwt,
            Object body,
            Object... uriVariables
    ) {
        try {
            RestClient.RequestBodySpec request = kafkaDisponible().method(method)
                    .uri(path, uriVariables)
                    .headers(headers -> {
                        if (jwt != null) {
                            headers.setBearerAuth(jwt.getTokenValue());
                        }
                    });
            ResponseEntity<String> response = (body == null)
                    ? request.retrieve().toEntity(String.class)
                    : request.contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toEntity(String.class);
            ResponseEntity.BodyBuilder builder = ResponseEntity.status(response.getStatusCode());
            MediaType contentType = response.getHeaders().getContentType();
            if (contentType != null) {
                builder.contentType(contentType);
            }
            return builder.body(response.getBody());
        } catch (RestClientResponseException ex) {
            MediaType contentType = ex.getResponseHeaders() != null && ex.getResponseHeaders().getContentType() != null
                    ? ex.getResponseHeaders().getContentType()
                    : MediaType.APPLICATION_PROBLEM_JSON;
            return ResponseEntity.status(ex.getStatusCode())
                    .contentType(contentType)
                    .body(ex.getResponseBodyAsString());
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Administrador de Kafka no disponible", ex);
        }
    }

    private void requireResource(String value, Set<String> allowed) {
        if (!allowed.contains(value)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Recurso desconocido");
        }
    }

    private Object get(RestClient client, String path, Jwt jwt, Object... params) {
        try {
            Object res = client.get().uri(path, params)
                    .headers(h -> {
                        if (jwt != null) {
                            h.setBearerAuth(jwt.getTokenValue());
                        }
                    })
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : List.of();
        } catch (RestClientResponseException ex) {
            throw new ResponseStatusException(ex.getStatusCode(), "El administrador no pudo completar la consulta", ex);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Administrador no disponible", ex);
        }
    }

    private static String tokenOf(Jwt jwt) {
        return jwt != null ? jwt.getTokenValue() : null;
    }
}
