package com.rutaexpress.catalog.config;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;

/**
 * Custom validator to verify the JWT 'aud' claim matches the Azure AD App Registration API URI
 */
public class AudienceValidator implements OAuth2TokenValidator<Jwt> {

    private final String expectedAudience;

    public AudienceValidator(String expectedAudience) {
        this.expectedAudience = expectedAudience;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        List<String> audiences = jwt.getAudience();
        String strippedExpected = expectedAudience.startsWith("api://")
            ? expectedAudience.substring("api://".length())
            : expectedAudience;
        boolean matches = audiences != null && (
            expectedAudience.isBlank() || audiences.stream().anyMatch(aud ->
                expectedAudience.equals(aud)
                    || strippedExpected.equals(aud)
                    || expectedAudience.equals("api://" + aud)
            )
        );
        if (matches) {
            return OAuth2TokenValidatorResult.success();
        }
        OAuth2Error error = new OAuth2Error(
            "invalid_token",
            "The required audience '" + expectedAudience + "' is missing or not matched in the token: " + audiences,
            null
        );
        return OAuth2TokenValidatorResult.failure(error);
    }
}
