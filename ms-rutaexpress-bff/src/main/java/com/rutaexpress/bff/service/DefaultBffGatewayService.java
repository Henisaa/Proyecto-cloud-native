package com.rutaexpress.bff.service;

import com.rutaexpress.bff.config.AzureJwtAuthenticationConverter;
import com.rutaexpress.bff.model.dto.DashboardBlock;
import com.rutaexpress.bff.model.dto.DashboardSummaryDto;
import com.rutaexpress.bff.model.dto.GatewayHealthDto;
import com.rutaexpress.bff.model.dto.UserProfileDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

@Service
public class DefaultBffGatewayService implements BffGatewayService {

    private static final Logger logger = LoggerFactory.getLogger(DefaultBffGatewayService.class);

    private final RestClient catalogClient;
    private final RestClient reportClient;
    private final RestClient auditClient;
    private final RestClient shipmentsClient;
    private final RestClient healthClient;
    private final String catalogUrl;
    private final String notifyUrl;
    private final String auditUrl;
    private final String reportUrl;
    private final String shipmentsUrl;
    private final String mqAdminUrl;
    private final String kafkaAdminUrl;
    private final boolean seguridadActiva;
    private final String issuerUri;

    public DefaultBffGatewayService(
            @Qualifier("catalogRestClient") RestClient catalogClient,
            @Qualifier("reportRestClient") RestClient reportClient,
            @Qualifier("auditRestClient") RestClient auditClient,
            @Qualifier("shipmentsRestClient") RestClient shipmentsClient,
            @Qualifier("healthRestClient") RestClient healthClient,
            @Value("${rutaexpress.services.catalog-url}") String catalogUrl,
            @Value("${rutaexpress.services.notify-url}") String notifyUrl,
            @Value("${rutaexpress.services.audit-url}") String auditUrl,
            @Value("${rutaexpress.services.report-url}") String reportUrl,
            @Value("${rutaexpress.services.shipments-url:http://localhost:8085}") String shipmentsUrl,
            @Value("${rutaexpress.services.mq-admin-url:http://localhost:8086}") String mqAdminUrl,
            @Value("${rutaexpress.services.kafka-admin-url:}") String kafkaAdminUrl,
            @Value("${app.security.enabled:true}") boolean seguridadActiva,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}") String issuerUri
    ) {
        this.catalogClient = catalogClient;
        this.reportClient = reportClient;
        this.auditClient = auditClient;
        this.shipmentsClient = shipmentsClient;
        this.healthClient = healthClient;
        this.catalogUrl = catalogUrl;
        this.notifyUrl = notifyUrl;
        this.auditUrl = auditUrl;
        this.reportUrl = reportUrl;
        this.shipmentsUrl = shipmentsUrl;
        this.mqAdminUrl = mqAdminUrl;
        this.kafkaAdminUrl = kafkaAdminUrl;
        this.seguridadActiva = seguridadActiva;
        this.issuerUri = issuerUri;
    }

    @Override
    public UserProfileDto getUserProfile(Jwt jwt) {
        if (jwt == null) {
            return new UserProfileDto(
                    "anonimo",
                    "usuario-invitado",
                    "Usuario Invitado",
                    null,
                    List.of(),
                    List.of(),
                    null
            );
        }

        List<String> roles = List.of();
        Object rolesClaim = jwt.getClaims().get("roles");
        if (rolesClaim instanceof List<?> list) {
            roles = list.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .map(AzureJwtAuthenticationConverter::normalizeRole)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
        }

        List<String> scopes = List.of();
        Object scp = jwt.getClaims().get("scp");
        if (scp == null) {
            scp = jwt.getClaims().get("scope");
        }
        if (scp instanceof String s) {
            scopes = Arrays.stream(s.split(" "))
                    .filter(part -> !part.isBlank())
                    .toList();
        } else if (scp instanceof List<?> list) {
            scopes = list.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .toList();
        }

        String tenantId = jwt.getClaimAsString("tid");
        String oid = firstNonNull(jwt.getClaimAsString("oid"), jwt.getSubject(), "desconocido");
        String username = firstNonNull(
                jwt.getClaimAsString("preferred_username"),
                jwt.getClaimAsString("upn"),
                jwt.getClaimAsString("email"),
                oid
        );
        String name = jwt.getClaimAsString("name");
        String email = firstNonNull(jwt.getClaimAsString("email"), jwt.getClaimAsString("preferred_username"));

        return new UserProfileDto(
                oid,
                username,
                name,
                email,
                roles,
                scopes,
                tenantId
        );
    }

    /**
     * Panel agregado por rol. Cada bloque se consulta por separado: si un servicio no responde (por ejemplo, report
     * con el perfil ep1 apagado), ese bloque se marca como no disponible y el resto del panel se entrega igual.
     */
    @Override
    public DashboardSummaryDto buildDashboard(Jwt jwt) {
        UserProfileDto profile = getUserProfile(jwt);
        Set<String> normalizedRoles = new LinkedHashSet<>(profile.roles());
        String primaryRole = List.of("ADMIN", "DESPACHADOR", "AUDITOR", "CLIENTE").stream()
                .filter(normalizedRoles::contains)
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException("No tiene un rol válido de RutaExpress"));
        String token = jwt != null ? jwt.getTokenValue() : "";
        List<String> avisos = new ArrayList<>();

        DashboardBlock envios = hasAnyRole(normalizedRoles, "ADMIN", "DESPACHADOR", "CLIENTE")
                ? bloque("los envíos", () -> fetchShipmentsSummary(token), avisos)
                : null;
        DashboardBlock catalogo = hasAnyRole(normalizedRoles, "ADMIN", "DESPACHADOR")
                ? bloque("el catálogo", () -> fetchCatalogServices(token), avisos)
                : null;
        DashboardBlock reportes = normalizedRoles.contains("ADMIN")
                ? bloque("los indicadores de reportes", () -> fetchKpis("last24h", token), avisos)
                : null;
        DashboardBlock auditoria = hasAnyRole(normalizedRoles, "ADMIN", "AUDITOR")
                ? bloque("la auditoría", () -> fetchAuditSummary(token), avisos)
                : null;

        String displayName = profile.name() != null ? profile.name() : profile.username();
        return new DashboardSummaryDto(
                primaryRole,
                "Bienvenido a RutaExpress, " + displayName,
                envios,
                catalogo,
                reportes,
                auditoria,
                avisos
        );
    }

    private DashboardBlock bloque(String nombre, Supplier<Object> consulta, List<String> avisos) {
        try {
            return DashboardBlock.available(consulta.get());
        } catch (DownstreamException e) {
            logger.warn("Panel: {} no disponible ({})", nombre, e.getMessage());
            avisos.add("No se pudo consultar " + nombre + ".");
            return DashboardBlock.unavailable(nombre + " no disponible");
        }
    }

    @Override
    public Object fetchCatalogServices(String token) {
        return llamarGet("ms-rutaexpress-catalog", () -> {
            Object result = catalogClient.get()
                    .uri("/api/catalog/services")
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(Object.class);
            if (result == null) {
                return List.of();
            }
            if (result instanceof Map<?, ?> map) {
                Object data = map.get("data");
                return data != null ? data : List.of();
            }
            return result;
        });
    }

    @Override
    public Object fetchCatalogService(long id, String token) {
        return llamarGet("ms-rutaexpress-catalog", () -> {
            Object result = catalogClient.get()
                    .uri("/api/catalog/services/{id}", id)
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(Object.class);
            if (result == null) {
                return Map.of();
            }
            if (result instanceof Map<?, ?> map) {
                Object data = map.get("data");
                return data != null ? data : result;
            }
            return result;
        });
    }

    @Override
    public Object updateCapacity(long serviceId, long capacityId, Map<String, Object> body, String token) {
        return llamar("ms-rutaexpress-catalog", () -> {
            Object result = catalogClient.put()
                    .uri("/api/catalog/services/{id}/capacities/{capacityId}", serviceId, capacityId)
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(Object.class);
            if (result == null) {
                return Map.of();
            }
            if (result instanceof Map<?, ?> map) {
                Object data = map.get("data");
                return data != null ? data : result;
            }
            return result;
        });
    }

    @Override
    public Object fetchKpis(String range, String token) {
        try {
            return desplegado("ms-rutaexpress-report", reportUrl, () -> {
                Object res = reportClient.get()
                        .uri("/api/report/kpis?range={range}", range)
                        .header("Authorization", "Bearer " + token)
                        .retrieve()
                        .body(Object.class);
                return res != null ? res : Map.of();
            });
        } catch (Exception e) {
            // Sin report (no desplegado o caído) los KPIs salen de los envíos, para que el inicio no quede vacío.
            logger.info("Reportes no disponibles, KPIs de respaldo desde envíos: {}", e.getMessage());
            Map<?, ?> resumen = resumenEnvios(token);
            long total = 0L;
            Map<?, ?> porEstado = Map.of();
            if (resumen != null) {
                if (resumen.get("total") instanceof Number num) {
                    total = num.longValue();
                }
                if (resumen.get("byStatus") instanceof Map<?, ?> statusMap) {
                    porEstado = statusMap;
                }
            }
            double horas = switch (range) {
                case "last1h" -> 1.0;
                case "last7d" -> 168.0;
                case "last30d" -> 720.0;
                default -> 24.0;
            };
            Map<String, Object> fallback = new LinkedHashMap<>();
            fallback.put("range", range);
            fallback.put("totalShipments", total);
            fallback.put("shipmentsPerHour", Math.round(total / horas * 100.0) / 100.0);
            // Constante del respaldo: el tiempo de entrega no se calcula desde los envíos.
            fallback.put("avgLeadTimeMinutes", 35.0);
            fallback.put("activeShipmentsByStatus", porEstado);
            return fallback;
        }
    }

    @Override
    public Object fetchTopServices(String range, String token) {
        try {
            return desplegado("ms-rutaexpress-report", reportUrl, () -> {
                Object res = reportClient.get()
                        .uri("/api/report/top-services?range={range}", range)
                        .header("Authorization", "Bearer " + token)
                        .retrieve()
                        .body(Object.class);
                return res != null ? res : List.of();
            });
        } catch (Exception e) {
            logger.info("Reportes no disponibles, servicios top de respaldo desde envíos: {}", e.getMessage());
            Map<?, ?> resumen = resumenEnvios(token);
            long total = (resumen != null && resumen.get("total") instanceof Number num) ? num.longValue() : 0L;
            if (total > 0) {
                return List.of(Map.of("serviceType", "STANDARD", "totalShipments", total, "percentage", 100.0));
            } else {
                return List.of();
            }
        }
    }

    /** Resumen de envíos para los respaldos de report; si shipments tampoco responde, null y las cifras quedan en cero. */
    private Map<?, ?> resumenEnvios(String token) {
        try {
            Object res = fetchShipmentsSummary(token);
            return res instanceof Map<?, ?> map ? map : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    @Override
    public Object fetchTimeline(String idEntidad, String token) {
        return desplegado("ms-rutaexpress-audit", auditUrl, () -> {
            Object res = auditClient.get()
                    .uri("/api/audit/entidad/{idEntidad}", idEntidad)
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : List.of();
        });
    }

    private Object fetchAuditSummary(String token) {
        return desplegado("ms-rutaexpress-audit", auditUrl, () -> {
            Object res = auditClient.get()
                    .uri("/api/audit?page=0&size=10")
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : List.of();
        });
    }

    /** Los filtros ya vienen validados por lista blanca desde el controlador; el cliente codifica los valores. */
    @Override
    public Object fetchShipments(Map<String, String> filtros, String token) {
        return llamarGet("ms-rutaexpress-shipments", () -> {
            Object res = shipmentsClient.get()
                    .uri(uri -> {
                        UriComponentsBuilder destino = UriComponentsBuilder.fromUri(uri.path("/api/shipments").build());
                        for (String key : filtros.keySet()) {
                            destino.queryParam(key, "{" + key + "}");
                        }
                        return destino.encode().buildAndExpand(filtros).toUri();
                    })
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : Map.of();
        });
    }

    @Override
    public Object fetchShipmentsSummary(String token) {
        return llamarGet("ms-rutaexpress-shipments", () -> {
            Object res = shipmentsClient.get()
                    .uri("/api/shipments/summary")
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : Map.of();
        });
    }

    @Override
    public Object fetchShipment(String id, String token) {
        return llamarGet("ms-rutaexpress-shipments", () -> {
            Object res = shipmentsClient.get()
                    .uri("/api/shipments/{id}", id)
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : Map.of();
        });
    }

    @Override
    public Object resolveAuditReference(String reference, String token) {
        return llamarGet("ms-rutaexpress-shipments", () -> {
            Object res = shipmentsClient.get()
                    .uri("/api/shipments/audit/resolve/{reference}", reference)
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : Map.of();
        });
    }

    /**
     * Línea de tiempo unificada: eventos de RabbitMQ (shipments) más la auditoría de Kafka de la EP1 (audit).
     * Si audit está apagado, se devuelve solo la de RabbitMQ y se indica con kafkaAvailable=false.
     */
    @Override
    public Object fetchShipmentTimeline(String id, String token) {
        Object rabbit = llamarGet("ms-rutaexpress-shipments", () -> {
            Object res = shipmentsClient.get()
                    .uri("/api/shipments/{id}/audit", id)
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : List.of();
        });

        Object kafka = null;
        try {
            kafka = fetchTimeline(id, token);
        } catch (DownstreamException e) {
            logger.info("Línea de tiempo: la auditoría de Kafka no está disponible ({})", e.getMessage());
        }

        List<Map<String, Object>> eventos = new ArrayList<>();
        if (rabbit instanceof List<?> rabbitList) {
            for (Object item : rabbitList) {
                if (item instanceof Map<?, ?> map) {
                    Map<String, Object> ev = new LinkedHashMap<>();
                    ev.put("source", "RABBITMQ");
                    ev.put("eventType", map.get("eventType"));
                    ev.put("routingKey", map.get("routingKey"));
                    Object detailObj = map.get("detail");
                    ev.put("detail", detailObj);
                    ev.put("actor", actorDeDetalle(detailObj instanceof String s ? s : null));
                    ev.put("occurredAt", map.get("occurredAt"));
                    eventos.add(ev);
                }
            }
        }
        if (kafka instanceof List<?> kafkaList) {
            for (Object item : kafkaList) {
                if (item instanceof Map<?, ?> map) {
                    Map<String, Object> ev = new LinkedHashMap<>();
                    ev.put("source", "KAFKA");
                    ev.put("eventType", map.get("tipoEvento"));
                    ev.put("routingKey", map.get("origen"));
                    ev.put("detail", map.get("datosPayload"));
                    ev.put("actor", map.get("usuarioResponsable"));
                    ev.put("occurredAt", map.get("fechaEvento"));
                    eventos.add(ev);
                }
            }
        }
        eventos.sort(Comparator.comparing(ev -> {
            Object occurredAt = ev.get("occurredAt");
            return occurredAt != null ? occurredAt.toString() : "";
        }));

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("shipmentId", id);
        response.put("kafkaAvailable", kafka != null);
        response.put("events", eventos);
        return response;
    }

    private String actorDeDetalle(String detalle) {
        if (detalle == null) {
            return null;
        }
        int idx = detalle.indexOf("actor=");
        if (idx < 0) {
            return null;
        }
        String after = detalle.substring(idx + "actor=".length());
        return after.isBlank() ? null : after;
    }

    @Override
    public Object createShipment(Map<String, Object> body, String token) {
        return llamar("ms-rutaexpress-shipments", () -> {
            Object res = shipmentsClient.post()
                    .uri("/api/shipments")
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : Map.of();
        });
    }

    @Override
    public Object changeShipmentStatus(String id, String status, String token) {
        return llamar("ms-rutaexpress-shipments", () -> {
            Object res = shipmentsClient.put()
                    .uri("/api/shipments/{id}/status", id)
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("status", status))
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : Map.of();
        });
    }

    @Override
    public Object retryShipmentCapacity(String id, String token) {
        return llamar("ms-rutaexpress-shipments", () -> {
            Object res = shipmentsClient.post()
                    .uri("/api/shipments/{id}/capacity/retry", id)
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(Object.class);
            return res != null ? res : Map.of();
        });
    }

    /**
     * Solo nombre y UP/DOWN según el health real de cada servicio; nunca las URLs internas. Un servicio sin URL
     * configurada no se informa: este stack no lo despliega.
     */
    @Override
    public GatewayHealthDto getStatus() {
        Map<String, String> servicios = new LinkedHashMap<>();
        servicios.put("shipments", shipmentsUrl);
        servicios.put("catalog", catalogUrl);
        servicios.put("notify", notifyUrl);
        servicios.put("rabbit-admin", mqAdminUrl);
        servicios.put("audit", auditUrl);
        servicios.put("report", reportUrl);
        servicios.put("kafka-admin", kafkaAdminUrl);

        Map<String, String> estados = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : servicios.entrySet()) {
            if (entry.getValue() != null && !entry.getValue().isBlank()) {
                estados.put(entry.getKey(), estadoDe(entry.getValue()));
            }
        }
        return new GatewayHealthDto(
                seguridadActiva && issuerUri != null && !issuerUri.isBlank(),
                estados
        );
    }

    private String estadoDe(String url) {
        try {
            healthClient.get().uri(url + "/actuator/health/readiness").retrieve().toBodilessEntity();
            return "UP";
        } catch (RestClientException e) {
            return "DOWN";
        }
    }

    /** Un servicio que este stack no despliega (URL vacía) no se consulta: se informa como no disponible. */
    private <T> T desplegado(String servicio, String url, Supplier<T> accion) {
        if (url == null || url.isBlank()) {
            throw new DownstreamException(HttpStatus.SERVICE_UNAVAILABLE, null, servicio);
        }
        return llamarGet(servicio, accion);
    }

    /** GET con un reintento si falla la conexión o se agota el tiempo (solo lecturas: son idempotentes). */
    private <T> T llamarGet(String servicio, Supplier<T> accion) {
        return llamar(servicio, () -> {
            try {
                return accion.get();
            } catch (ResourceAccessException e) {
                logger.info("{}: nuevo intento tras un fallo de conexión ({})", servicio, e.getMessage());
                return accion.get();
            }
        });
    }

    /** Traduce los fallos HTTP del microservicio a DownstreamException, conservando código y cuerpo. */
    private <T> T llamar(String servicio, Supplier<T> accion) {
        try {
            return accion.get();
        } catch (RestClientResponseException e) {
            logger.warn("{} respondió con error {}", servicio, e.getStatusCode().value());
            throw new DownstreamException(e.getStatusCode(), e.getResponseBodyAsString(), servicio, e);
        } catch (ResourceAccessException e) {
            logger.warn("{} no disponible: {}", servicio, e.getMessage());
            boolean agotado = e.getCause() instanceof HttpTimeoutException || e.getCause() instanceof SocketTimeoutException;
            throw new DownstreamException(
                    agotado ? HttpStatus.GATEWAY_TIMEOUT : HttpStatus.SERVICE_UNAVAILABLE,
                    null,
                    servicio,
                    e
            );
        } catch (RestClientException e) {
            logger.warn("{} falló: {}", servicio, e.getMessage());
            throw new DownstreamException(HttpStatus.SERVICE_UNAVAILABLE, null, servicio, e);
        }
    }

    private static boolean hasAnyRole(Set<String> roles, String... targets) {
        for (String t : targets) {
            if (roles.contains(t)) {
                return true;
            }
        }
        return false;
    }

    private static String firstNonNull(String... values) {
        for (String v : values) {
            if (v != null) {
                return v;
            }
        }
        return null;
    }
}
