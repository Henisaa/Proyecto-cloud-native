package com.rutaexpress.notify;

import java.time.Instant;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Reemplaza la validación criptográfica del IDaaS durante las pruebas.
 * El valor del token es el rol a simular: "admin", "operator" o "anonymous".
 */
@Configuration
public class StubJwtDecoderConfiguration {

	@Bean
	public JwtDecoder jwtDecoder() {
		return token -> {
			List<String> roles = switch (token) {
				case "admin" -> List.of("Admin");
				case "operator" -> List.of("Operador del dominio");
				default -> List.of();
			};
			return Jwt.withTokenValue(token)
				.header("alg", "none")
				.subject("tester")
				.claim("roles", roles)
				.issuedAt(Instant.now())
				.expiresAt(Instant.now().plusSeconds(3600))
				.build();
		};
	}
}
