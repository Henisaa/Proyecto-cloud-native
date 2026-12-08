package com.rutaexpress.shipments.configuracion;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;

public class AudienceValidator implements OAuth2TokenValidator<Jwt> {

    private final String expectedAudience;

    public AudienceValidator(String expectedAudience) {
        this.expectedAudience = expectedAudience;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        List<String> audiences = jwt.getAudience();
        String expectedWithoutPrefix = expectedAudience.startsWith("api://")
                ? expectedAudience.substring("api://".length())
                : expectedAudience;
        boolean matches = expectedAudience.isBlank()
                || (audiences != null && audiences.stream().anyMatch(aud ->
                        aud.equals(expectedAudience)
                                || aud.equals(expectedWithoutPrefix)
                                || ("api://" + aud).equals(expectedAudience)));

        if (matches) {
            return OAuth2TokenValidatorResult.success();
        }
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error(
                        "invalid_token",
                        "El audience del token " + audiences + " no coincide con el esperado: " + expectedAudience,
                        null
                )
        );
    }
}
