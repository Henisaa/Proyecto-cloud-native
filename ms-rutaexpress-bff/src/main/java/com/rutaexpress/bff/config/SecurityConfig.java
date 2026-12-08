package com.rutaexpress.bff.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebSecurity
@Import(MethodSecurityConfig.class)
public class SecurityConfig {

    private final String issuerUri;
    private final String expectedAudience;
    private final boolean securityEnabled;
    private final String corsAllowedOrigins;
    private final ObjectMapper objectMapper;

    public SecurityConfig(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:https://login.microsoftonline.com/bc307149-9a0a-45b8-9f7d-2dfc104f9a09/v2.0}") String issuerUri,
            @Value("${rutaexpress.security.audience:api://f3136620-804c-4b15-b22d-b6fad957937e}") String expectedAudience,
            @Value("${app.security.enabled:true}") boolean securityEnabled,
            @Value("${rutaexpress.cors.allowed-origins:}") String corsAllowedOrigins,
            ObjectMapper objectMapper
    ) {
        this.issuerUri = issuerUri;
        this.expectedAudience = expectedAudience;
        this.securityEnabled = securityEnabled;
        this.corsAllowedOrigins = corsAllowedOrigins;
        this.objectMapper = objectMapper;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(fuenteCors()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(customAuthenticationEntryPoint())
                        .accessDeniedHandler(customAccessDeniedHandler())
                )
                .authorizeHttpRequests(auth -> {
                    // Endpoints públicos de diagnóstico y documentación
                    auth.requestMatchers(
                            "/actuator/health/**",
                            "/actuator/info/**",
                            "/v3/api-docs/**",
                            "/swagger-ui/**",
                            "/swagger-ui.html"
                    ).permitAll();

                    if (securityEnabled) {
                        // Autorización granular por roles de negocio de Azure AD
                        auth
                                .requestMatchers("/actuator/prometheus", "/actuator/prometheus/**").hasRole("ADMIN")
                                // /api/admin/** es la ruta pública de administración (frontend y API Gateway)
                                .requestMatchers("/api/bff/admin/**", "/api/admin/**").hasRole("ADMIN")
                                .requestMatchers("/api/bff/status").hasRole("ADMIN")
                                .requestMatchers("/api/bff/report/**").hasRole("ADMIN")
                                .requestMatchers("/api/bff/audit/**").hasAnyRole("ADMIN", "AUDITOR")
                                .requestMatchers("/api/bff/catalog/manage/**").hasRole("ADMIN")
                                .requestMatchers("/api/bff/catalog/**").hasAnyRole("ADMIN", "DESPACHADOR", "CLIENTE")
                                .requestMatchers("/api/bff/dashboard", "/api/bff/dashboard/**").hasAnyRole("ADMIN", "DESPACHADOR", "CLIENTE", "AUDITOR")
                                .requestMatchers("/api/bff/auth/**").authenticated()
                                .requestMatchers("/api/bff/**").authenticated()
                                .anyRequest().authenticated();
                    } else {
                        auth.anyRequest().permitAll();
                    }
                });

        if (securityEnabled) {
            http.oauth2ResourceServer(oauth2 -> oauth2
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(grantedAuthoritiesExtractor()))
            );
        }

        return http.build();
    }

    /**
     * CORS propio solo para el modo local (sin API Gateway): CORS_ALLOWED_ORIGINS=http://localhost:4200.
     * Sin orígenes no se registra ninguna configuración y el BFF no agrega cabeceras CORS (comportamiento en la nube).
     */
    private CorsConfigurationSource fuenteCors() {
        UrlBasedCorsConfigurationSource fuente = new UrlBasedCorsConfigurationSource();
        List<String> origenes = Arrays.stream(corsAllowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        if (!origenes.isEmpty()) {
            CorsConfiguration configuracion = new CorsConfiguration();
            configuracion.setAllowedOrigins(origenes);
            configuracion.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
            configuracion.setAllowedHeaders(List.of("Authorization", "Content-Type"));
            configuracion.setExposedHeaders(List.of("Location"));
            configuracion.setAllowCredentials(false);
            configuracion.setMaxAge(3600L);
            fuente.registerCorsConfiguration("/api/**", configuracion);
        }
        return fuente;
    }

    @Bean
    public AzureJwtAuthenticationConverter grantedAuthoritiesExtractor() {
        return new AzureJwtAuthenticationConverter();
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(name = "app.security.enabled", havingValue = "true", matchIfMissing = true)
    public JwtDecoder jwtDecoder() {
        NimbusJwtDecoder nimbusJwtDecoder;
        if (issuerUri.contains("common") || issuerUri.contains("{tenantid}")) {
            nimbusJwtDecoder = NimbusJwtDecoder
                    .withJwkSetUri("https://login.microsoftonline.com/common/discovery/v2.0/keys")
                    .build();
        } else {
            try {
                nimbusJwtDecoder = (NimbusJwtDecoder) JwtDecoders.fromIssuerLocation(issuerUri);
            } catch (Exception e) {
                String tenantCandidate = extractTenantCandidate(issuerUri);
                String jwkUri = (!tenantCandidate.isBlank() && !tenantCandidate.equals(issuerUri))
                        ? "https://login.microsoftonline.com/" + tenantCandidate + "/discovery/v2.0/keys"
                        : "https://login.microsoftonline.com/common/discovery/v2.0/keys";
                nimbusJwtDecoder = NimbusJwtDecoder.withJwkSetUri(jwkUri).build();
            }
        }
        AudienceValidator audienceValidator = new AudienceValidator(expectedAudience);
        OAuth2TokenValidator<Jwt> withIssuer = JwtValidators.createDefaultWithIssuer(issuerUri);
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(withIssuer, audienceValidator);
        nimbusJwtDecoder.setJwtValidator(validator);
        return nimbusJwtDecoder;
    }

    private static String extractTenantCandidate(String uri) {
        String marker = "microsoftonline.com/";
        int idx = uri.indexOf(marker);
        String after = idx >= 0 ? uri.substring(idx + marker.length()) : uri;
        int v2Idx = after.indexOf("/v2.0");
        String before = v2Idx >= 0 ? after.substring(0, v2Idx) : after;
        int start = 0;
        int end = before.length();
        while (start < end && before.charAt(start) == '/') {
            start++;
        }
        while (end > start && before.charAt(end - 1) == '/') {
            end--;
        }
        return before.substring(start, end);
    }

    @Bean
    public AuthenticationEntryPoint customAuthenticationEntryPoint() {
        return (request, response, authException) -> {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("timestamp", Instant.now().toString());
            body.put("status", HttpStatus.UNAUTHORIZED.value());
            body.put("error", "Unauthorized");
            body.put("message", authException.getMessage() != null ? authException.getMessage() : "Token JWT no proporcionado o inválido");
            body.put("path", request.getRequestURI());
            objectMapper.writeValue(response.getOutputStream(), body);
        };
    }

    @Bean
    public AccessDeniedHandler customAccessDeniedHandler() {
        return (request, response, accessDeniedException) -> {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("timestamp", Instant.now().toString());
            body.put("status", HttpStatus.FORBIDDEN.value());
            body.put("error", "Forbidden");
            body.put("message", "No tiene los roles requeridos en Azure AD para acceder a este recurso");
            body.put("path", request.getRequestURI());
            objectMapper.writeValue(response.getOutputStream(), body);
        };
    }
}
