package com.rutaexpress.shipments.configuracion;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class CatalogoConfig {

    private final String catalogoUrl;
    private final long conexionMs;
    private final long lecturaMs;

    public CatalogoConfig(
            @Value("${app.catalogo.url:http://localhost:8081}") String catalogoUrl,
            @Value("${app.catalogo.connect-timeout-ms:2000}") long conexionMs,
            @Value("${app.catalogo.read-timeout-ms:5000}") long lecturaMs
    ) {
        this.catalogoUrl = catalogoUrl;
        this.conexionMs = conexionMs;
        this.lecturaMs = lecturaMs;
    }

    /** Con timeouts: un catálogo lento nunca retiene la petición más allá de los 30 s del API Gateway. */
    @Bean
    public RestClient catalogoRestClient(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofMillis(conexionMs));
        fabrica.setReadTimeout(Duration.ofMillis(lecturaMs));
        return builder.baseUrl(catalogoUrl).requestFactory(fabrica).build();
    }
}
