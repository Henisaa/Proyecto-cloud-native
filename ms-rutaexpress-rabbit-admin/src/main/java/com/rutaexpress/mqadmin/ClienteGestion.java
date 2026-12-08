package com.rutaexpress.mqadmin;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Cliente de la API de gestión HTTP de RabbitMQ. Prueba los nodos en orden: si rabbit1 no responde
 * se consulta rabbit2, porque todos los nodos de un clúster comparten el mismo estado.
 */
@Component
public class ClienteGestion {

    private final List<String> bases;
    private final RestClient http;

    public ClienteGestion(
            @Value("${app.mq.management-urls}") List<String> urls,
            @Value("${spring.rabbitmq.username}") String usuario,
            @Value("${spring.rabbitmq.password}") String clave
    ) {
        this.bases = urls.stream()
                .map(url -> stripTrailingSlashes(url.trim()))
                .filter(url -> !url.isEmpty())
                .toList();

        // HTTP/1.1 fijo: el servidor de gestión de RabbitMQ no soporta bien el upgrade h2c que intenta el cliente por defecto.
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(Duration.ofSeconds(5))
                        .build()
        );
        requestFactory.setReadTimeout(Duration.ofSeconds(10));

        this.http = RestClient.builder()
                .requestFactory(requestFactory)
                .defaultHeaders(headers -> headers.setBasicAuth(usuario, clave))
                .build();
    }

    /** Devuelve el cuerpo o null si el recurso no existe (404). Lanza BrokerNoDisponibleException si ningún nodo responde. */
    public <T> T obtener(String ruta, Class<T> tipo) {
        RestClientException ultimo = null;
        for (String base : bases) {
            try {
                return http.get().uri(URI.create(base + ruta)).retrieve().body(tipo);
            } catch (HttpClientErrorException ex) {
                if (ex.getStatusCode().value() == 404) {
                    return null;
                }
                throw new BrokerNoDisponibleException(
                        "RabbitMQ rechazó la consulta de gestión (HTTP " + ex.getStatusCode().value()
                                + "); revise RABBITMQ_USERNAME y RABBITMQ_PASSWORD",
                        ex
                );
            } catch (RestClientException ex) {
                ultimo = ex;
            }
        }
        throw new BrokerNoDisponibleException(
                "Ningún nodo de gestión de RabbitMQ responde: " + String.join(", ", bases),
                ultimo
        );
    }

    public boolean existe(String ruta) {
        return obtener(ruta, Object.class) != null;
    }

    public Map<?, ?> objeto(String ruta) {
        return obtener(ruta, Map.class);
    }

    public List<Map<?, ?>> lista(String ruta) {
        List<?> raw = obtener(ruta, List.class);
        if (raw == null) {
            return List.of();
        }
        List<Map<?, ?>> resultado = new ArrayList<>();
        for (Object elemento : raw) {
            if (elemento instanceof Map<?, ?> mapa) {
                resultado.add(mapa);
            }
        }
        return resultado;
    }

    /** PUT con cuerpo JSON (políticas). Un 400 de RabbitMQ se traduce a IllegalArgumentException. */
    public void escribir(String ruta, Object cuerpo) {
        RestClientException ultimo = null;
        for (String base : bases) {
            try {
                http.put()
                        .uri(URI.create(base + ruta))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(cuerpo)
                        .retrieve()
                        .toBodilessEntity();
                return;
            } catch (HttpClientErrorException ex) {
                if (ex.getStatusCode().value() == 400) {
                    throw new IllegalArgumentException(
                            "RabbitMQ rechazó la configuración: " + ex.getResponseBodyAsString(),
                            ex
                    );
                }
                throw new BrokerNoDisponibleException(
                        "RabbitMQ no pudo aplicar la configuración (HTTP " + ex.getStatusCode().value() + ")",
                        ex
                );
            } catch (RestClientException ex) {
                ultimo = ex;
            }
        }
        throw new BrokerNoDisponibleException(
                "Ningún nodo de gestión de RabbitMQ responde: " + String.join(", ", bases),
                ultimo
        );
    }

    private static String stripTrailingSlashes(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/') {
            end--;
        }
        return value.substring(0, end);
    }
}
