package com.rutaexpress.notify.config;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

	private static final String ROLES_CLAIM = "roles";

	@Bean
	@ConditionalOnProperty(name = "rutaexpress.security.enabled", havingValue = "true", matchIfMissing = true)
	public SecurityFilterChain securedFilterChain(HttpSecurity http) throws Exception {
		return http
			.csrf(AbstractHttpConfigurer::disable)
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
				.requestMatchers("/actuator/prometheus").hasRole("ADMIN")
				.anyRequest().authenticated()
			)
			.oauth2ResourceServer(resource -> resource
				.jwt(jwt -> jwt.jwtAuthenticationConverter(rolesConverter()))
			)
			.build();
	}

	@Bean
	@ConditionalOnProperty(name = "rutaexpress.security.enabled", havingValue = "false")
	public SecurityFilterChain developmentFilterChain(HttpSecurity http) throws Exception {
		return http
			.csrf(AbstractHttpConfigurer::disable)
			.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
			.build();
	}

	/** Los roles de Azure AD se emiten como en el App Registration ("Admin"); Spring espera ROLE_ADMIN. */
	private Converter<Jwt, AbstractAuthenticationToken> rolesConverter() {
		return jwt -> {
			List<String> rawRoles = jwt.getClaimAsStringList(ROLES_CLAIM);
			List<SimpleGrantedAuthority> authorities = (rawRoles == null ? List.<String>of() : rawRoles).stream()
				.map(SecurityConfig::normalizeRole)
				.filter(Objects::nonNull)
				.distinct()
				.map(role -> new SimpleGrantedAuthority("ROLE_" + role))
				.toList();
			String principal = jwt.getSubject() != null ? jwt.getSubject() : jwt.getTokenValue();
			return new JwtAuthenticationToken(jwt, authorities, principal);
		};
	}

	static String normalizeRole(String role) {
		if (role == null) {
			return null;
		}
		String trimmed = role.trim().toUpperCase(Locale.ROOT);
		String value = trimmed.startsWith("ROLE_") ? trimmed.substring("ROLE_".length()) : trimmed;
		return switch (value) {
			case "OPERADOR DEL DOMINIO", "OPERADOR" -> "DESPACHADOR";
			case "CLIENTE DEL DOMINIO" -> "CLIENTE";
			case "ADMIN", "DESPACHADOR", "CLIENTE", "AUDITOR" -> value;
			default -> null;
		};
	}
}
