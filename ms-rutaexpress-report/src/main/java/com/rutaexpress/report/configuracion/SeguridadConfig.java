package com.rutaexpress.report.configuracion;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Configuration
@EnableMethodSecurity
public class SeguridadConfig {

    @Bean
    @ConditionalOnProperty(name = "app.security.enabled", havingValue = "true", matchIfMissing = true)
    public SecurityFilterChain secured(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/actuator/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").hasRole("ADMIN")
                        .requestMatchers("/api/**").hasAnyRole("ADMIN")
                        .anyRequest().denyAll()
                )
                .oauth2ResourceServer(resource -> resource.jwt(config ->
                        config.jwtAuthenticationConverter(jwt -> {
                            List<String> claimRoles = jwt.getClaimAsStringList("roles");
                            List<SimpleGrantedAuthority> roles = (claimRoles == null ? List.<String>of() : claimRoles)
                                    .stream()
                                    .map(SeguridadConfig::normalizeRole)
                                    .filter(Objects::nonNull)
                                    .distinct()
                                    .map(r -> new SimpleGrantedAuthority("ROLE_" + r))
                                    .toList();
                            String subject = jwt.getSubject() != null ? jwt.getSubject() : "usuario";
                            return new JwtAuthenticationToken(jwt, roles, subject);
                        })
                ))
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "app.security.enabled", havingValue = "false")
    public SecurityFilterChain local(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .build();
    }

    static String normalizeRole(String role) {
        if (role == null) {
            return null;
        }
        String value = role.trim().toUpperCase(Locale.ROOT);
        if (value.startsWith("ROLE_")) {
            value = value.substring("ROLE_".length());
        }
        return switch (value) {
            case "OPERADOR DEL DOMINIO", "OPERADOR" -> "DESPACHADOR";
            case "CLIENTE DEL DOMINIO" -> "CLIENTE";
            case "ADMIN", "DESPACHADOR", "CLIENTE", "AUDITOR" -> value;
            default -> null;
        };
    }
}
