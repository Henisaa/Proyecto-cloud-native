package com.rutaexpress.bff.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * Clientes hacia los microservicios internos, siempre con timeouts: conexión de 2 s y lectura de 8 s por defecto,
 * por debajo de los 30 s que el API Gateway espera a la integración.
 */
@Configuration
public class RestClientConfig {

    private final String catalogUrl;
    private final String notifyUrl;
    private final String auditUrl;
    private final String reportUrl;
    private final String shipmentsUrl;
    private final long conexionMs;
    private final long lecturaMs;

    public RestClientConfig(
            @Value("${rutaexpress.services.catalog-url}") String catalogUrl,
            @Value("${rutaexpress.services.notify-url}") String notifyUrl,
            @Value("${rutaexpress.services.audit-url}") String auditUrl,
            @Value("${rutaexpress.services.report-url}") String reportUrl,
            @Value("${rutaexpress.services.shipments-url:http://localhost:8085}") String shipmentsUrl,
            @Value("${rutaexpress.http.connect-timeout-ms:2000}") long conexionMs,
            @Value("${rutaexpress.http.read-timeout-ms:8000}") long lecturaMs
    ) {
        this.catalogUrl = catalogUrl;
        this.notifyUrl = notifyUrl;
        this.auditUrl = auditUrl;
        this.reportUrl = reportUrl;
        this.shipmentsUrl = shipmentsUrl;
        this.conexionMs = conexionMs;
        this.lecturaMs = lecturaMs;
    }

    private RestClient cliente(String url) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofMillis(conexionMs)).build()
        );
        factory.setReadTimeout(Duration.ofMillis(lecturaMs));
        return RestClient.builder()
                .baseUrl(url)
                .requestFactory(factory)
                .build();
    }

    @Bean
    public RestClient catalogRestClient() {
        return cliente(catalogUrl);
    }

    @Bean
    public RestClient notifyRestClient() {
        return cliente(notifyUrl);
    }

    @Bean
    public RestClient auditRestClient() {
        return cliente(auditUrl);
    }

    @Bean
    public RestClient reportRestClient() {
        return cliente(reportUrl);
    }

    @Bean
    public RestClient shipmentsRestClient() {
        return cliente(shipmentsUrl);
    }

    /** Sin URL base: se usa para consultar el estado de salud de cualquier servicio con un timeout corto. */
    @Bean
    public RestClient healthRestClient() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofMillis(1500)).build()
        );
        factory.setReadTimeout(Duration.ofMillis(2500));
        return RestClient.builder()
                .requestFactory(factory)
                .build();
    }
}
