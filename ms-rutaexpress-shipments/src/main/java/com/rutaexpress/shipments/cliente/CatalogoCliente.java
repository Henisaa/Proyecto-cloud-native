package com.rutaexpress.shipments.cliente;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Consulta síncrona de disponibilidad al microservicio de catálogo (validación al crear el envío).
 * La reserva y la liberación de cupo no se hacen aquí: viajan como comandos por RabbitMQ.
 */
@Component
public class CatalogoCliente {

    private static final Logger logger = LoggerFactory.getLogger(CatalogoCliente.class);

    private final RestClient catalogoRestClient;
    private final boolean catalogoEnabled;

    public CatalogoCliente(
            RestClient catalogoRestClient,
            @Value("${app.catalogo.enabled:true}") boolean catalogoEnabled
    ) {
        this.catalogoRestClient = catalogoRestClient;
        this.catalogoEnabled = catalogoEnabled;
    }

    public boolean isHabilitado() {
        return catalogoEnabled;
    }

    public ResultadoCapacidad verificarCapacidad(
            long serviceId,
            String zone,
            BigDecimal weightKg,
            BigDecimal volumeM3,
            int packagesCount,
            String token
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("zone", zone);
        body.put("weightKg", weightKg);
        body.put("volumeM3", volumeM3);
        body.put("packagesCount", packagesCount);

        JsonNode data = llamar(serviceId, "capacity/check", body, token);
        if (data == null) {
            throw new ServicioCatalogoNoEncontradoException("El servicio " + serviceId + " no existe en el catálogo");
        }

        return new ResultadoCapacidad(
                data.path("serviceId").asLong(serviceId),
                data.path("serviceCode").asText(null),
                data.path("available").asBoolean(false),
                data.path("vehicleTypeSelected").asText(null),
                data.path("remainingSlots").asInt(0),
                data.path("message").asText("")
        );
    }

    /** Mensaje que devolvió catalog en su cuerpo de error; si no hay, el texto de HTTP. */
    private String mensajeDe(RestClientResponseException ex) {
        try {
            String msg = JsonMapper.builder().build().readTree(ex.getResponseBodyAsString()).path("message").asText("");
            return msg.isBlank() ? "solicitud inválida" : msg;
        } catch (Exception ignored) {
            return "solicitud inválida";
        }
    }

    private JsonNode llamar(long serviceId, String operacion, Map<String, Object> body, String token) {
        if (!catalogoEnabled) {
            logger.debug("Integración con catálogo deshabilitada; se omite {}", operacion);
            return null;
        }

        try {
            RestClient.RequestBodySpec peticion = catalogoRestClient.post()
                    .uri("/api/catalog/services/{id}/" + operacion, serviceId)
                    .contentType(MediaType.APPLICATION_JSON);
            if (token != null && !token.isBlank()) {
                peticion.header("Authorization", "Bearer " + token);
            }
            JsonNode respuesta = peticion.body(body).retrieve().body(JsonNode.class);
            return respuesta != null ? respuesta.path("data") : null;
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            if (code == 404) {
                throw new ServicioCatalogoNoEncontradoException("El servicio " + serviceId + " no existe en el catálogo (404)");
            } else if (code == 409) {
                throw new CapacidadNoDisponibleException("Catálogo rechazó '" + operacion + "': sin capacidad disponible (409)");
            } else if (code == 400) {
                throw new IllegalArgumentException("Catálogo rechazó la solicitud: " + mensajeDe(ex));
            } else {
                throw new CatalogoNoDisponibleException("Error del catálogo en '" + operacion + "' (HTTP " + code + ")", ex);
            }
        } catch (Exception ex) {
            throw new CatalogoNoDisponibleException("No fue posible contactar al catálogo: " + ex.getMessage(), ex);
        }
    }
}
