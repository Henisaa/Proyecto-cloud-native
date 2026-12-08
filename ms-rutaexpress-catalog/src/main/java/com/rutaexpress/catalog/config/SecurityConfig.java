package com.rutaexpress.catalog.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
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
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@Import(MethodSecurityConfig.class)
public class SecurityConfig {

    private final String issuerUri;
    private final String audience;
    private final boolean securityEnabled;

    public SecurityConfig(
        @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:https://login.microsoftonline.com/common/v2.0}")
        String issuerUri,
        @Value("${app.security.azure.audience:api://rutaexpress-catalog}")
        String audience,
        @Value("${app.security.enabled:true}")
        boolean securityEnabled
    ) {
        this.issuerUri = issuerUri;
        this.audience = audience;
        this.securityEnabled = securityEnabled;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> {
                auth
                    // Public endpoints: Swagger / OpenAPI documentation
                    .requestMatchers(
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                        "/v3/api-docs/**",
                        "/api-docs/**"
                    ).permitAll()
                    // Actuator: solo las probes de salud son públicas; las métricas exigen el rol ADMIN
                    .requestMatchers(
                        "/actuator/health",
                        "/actuator/health/**",
                        "/actuator/info"
                    ).permitAll();

                if (securityEnabled) {
                    auth.requestMatchers("/actuator/prometheus", "/actuator/prometheus/**").hasRole("ADMIN");
                    // Protected catalog domain endpoints
                    auth.requestMatchers("/api/catalog/**").authenticated();
                    auth.anyRequest().authenticated();
                } else {
                    // Bypass in mock/test profile if explicitly disabled
                    auth.anyRequest().permitAll();
                }
            });

        if (securityEnabled) {
            http.oauth2ResourceServer(oauth2 ->
                oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(grantedAuthoritiesExtractor()))
            );
        }

        return http.build();
    }

    /**
     * Maps Azure AD claims ("roles", "scp", "scope") into Spring Security GrantedAuthority
     * Prepending 'ROLE_' for application roles defined in Azure App Registration.
     */
    @Bean
    public AzureJwtAuthenticationConverter grantedAuthoritiesExtractor() {
        return new AzureJwtAuthenticationConverter();
    }

    /**
     * Validates Issuer, Expiration and Audience claim according to Azure AD specs
     */
    @Bean
    @ConditionalOnProperty(name = "app.security.enabled", havingValue = "true", matchIfMissing = true)
    public JwtDecoder jwtDecoder() {
        NimbusJwtDecoder jwtDecoder = (NimbusJwtDecoder) JwtDecoders.fromIssuerLocation(issuerUri);
        OAuth2TokenValidator<Jwt> audienceValidator = new AudienceValidator(audience);
        OAuth2TokenValidator<Jwt> withIssuer = JwtValidators.createDefaultWithIssuer(issuerUri);
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(withIssuer, audienceValidator);
        jwtDecoder.setJwtValidator(validator);
        return jwtDecoder;
    }
}
