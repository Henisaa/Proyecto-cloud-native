package com.rutaexpress.bff.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;

/** Reenvía las operaciones del BFF al administrador RabbitMQ conservando estado y cuerpo. */
@Component
public class MqAdminCliente {

    private final RestClient client;

    public MqAdminCliente(@Value("${rutaexpress.services.mq-admin-url}") String url) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
        );
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.client = RestClient.builder()
                .baseUrl(url)
                .requestFactory(factory)
                .build();
    }

    public ResponseEntity<String> enviar(
            HttpMethod method,
            String path,
            String token,
            Object body,
            Object... uriVariables
    ) {
        try {
            RestClient.RequestBodySpec request = client.method(method)
                    .uri(path, uriVariables)
                    .headers(headers -> {
                        if (token != null) {
                            headers.setBearerAuth(token);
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
            return ResponseEntity.status(ex.getStatusCode())
                    .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .body(ex.getResponseBodyAsString());
        } catch (RestClientException ex) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .body("{\"type\":\"about:blank\",\"title\":\"Service Unavailable\",\"status\":503,\"detail\":\"Administrador de RabbitMQ no disponible\"}");
        }
    }
}
