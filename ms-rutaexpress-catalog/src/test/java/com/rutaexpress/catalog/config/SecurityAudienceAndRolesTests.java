package com.rutaexpress.catalog.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityAudienceAndRolesTests {

    private final SecurityConfig securityConfig = new SecurityConfig(
        "https://login.microsoftonline.com/common/v2.0",
        "api://rutaexpress-catalog",
        true
    );

    @Test
    @DisplayName("AudienceValidator should accept token with matching audience")
    void audienceValidatorShouldAcceptMatchingAudience() {
        AudienceValidator validator = new AudienceValidator("api://rutaexpress-catalog");

        Jwt jwt = Jwt.withTokenValue("mock-token")
            .header("alg", "RS256")
            .claim("sub", "user-123")
            .audience(List.of("api://rutaexpress-catalog"))
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(3600))
            .build();

        OAuth2TokenValidatorResult result = validator.validate(jwt);
        assertFalse(result.hasErrors(), "Validation should succeed when audience matches");
    }

    @Test
    @DisplayName("AudienceValidator should reject token with invalid or missing audience")
    void audienceValidatorShouldRejectInvalidAudience() {
        AudienceValidator validator = new AudienceValidator("api://rutaexpress-catalog");

        Jwt jwt = Jwt.withTokenValue("mock-token")
            .header("alg", "RS256")
            .claim("sub", "user-123")
            .audience(List.of("api://different-service"))
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(3600))
            .build();

        OAuth2TokenValidatorResult result = validator.validate(jwt);
        assertTrue(result.hasErrors(), "Validation should fail when audience does not match");
        assertEquals("invalid_token", result.getErrors().iterator().next().getErrorCode());
    }

    @Test
    @DisplayName("grantedAuthoritiesExtractor should map Azure AD roles claim to Spring GrantedAuthority")
    void grantedAuthoritiesExtractorShouldMapAzureAdRolesClaim() {
        AzureJwtAuthenticationConverter converter = securityConfig.grantedAuthoritiesExtractor();

        Jwt jwt = Jwt.withTokenValue("mock-token")
            .header("alg", "RS256")
            .claim("sub", "courier-admin-01")
            .claim("roles", List.of("Admin", "Operador"))
            .claim("scp", "Catalog.Read Catalog.Write")
            .audience(List.of("api://rutaexpress-catalog"))
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(3600))
            .build();

        AbstractAuthenticationToken authToken = converter.convert(jwt);
        assertNotNull(authToken);

        Collection<GrantedAuthority> authorities = authToken.getAuthorities();
        assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_ADMIN")));
        assertTrue(authorities.contains(new SimpleGrantedAuthority("ROLE_DESPACHADOR")));
        assertTrue(authorities.contains(new SimpleGrantedAuthority("SCOPE_Catalog.Read")));
        assertTrue(authorities.contains(new SimpleGrantedAuthority("SCOPE_Catalog.Write")));
        assertEquals("courier-admin-01", authToken.getName());
    }
}
