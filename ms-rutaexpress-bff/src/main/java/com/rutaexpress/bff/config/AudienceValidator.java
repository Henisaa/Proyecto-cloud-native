package com.rutaexpress.bff.config;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Set;

/**
 * Validador de claim 'aud' para tokens de Azure AD.
 * Admite tanto el Application ID URI (api://<CLIENT_ID>) como el Client ID directo (<CLIENT_ID>).
 */
public class AudienceValidator implements OAuth2TokenValidator<Jwt> {

    private final String expectedAudience;

    public AudienceValidator(String expectedAudience) {
        this.expectedAudience = expectedAudience;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        if (expectedAudience == null || expectedAudience.isBlank()) {
            return OAuth2TokenValidatorResult.success();
        }
        List<String> audiences = jwt.getAudience() != null ? jwt.getAudience() : List.of();
        String altAudience = expectedAudience.startsWith("api://")
                ? expectedAudience.substring("api://".length())
                : "api://" + expectedAudience;
        Set<String> validAudiences = Set.of(expectedAudience, altAudience);
        if (audiences.stream().anyMatch(validAudiences::contains)) {
            return OAuth2TokenValidatorResult.success();
        } else {
            OAuth2Error error = new OAuth2Error(
                    "invalid_token",
                    "El audience del token no coincide con el configurado para RutaExpress: " + audiences,
                    null
            );
            return OAuth2TokenValidatorResult.failure(error);
        }
    }
}
