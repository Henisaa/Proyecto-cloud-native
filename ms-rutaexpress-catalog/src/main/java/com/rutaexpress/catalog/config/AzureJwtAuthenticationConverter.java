package com.rutaexpress.catalog.config;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Concrete Converter to preserve generic types <Jwt, AbstractAuthenticationToken>
 * for Spring's GenericConversionService inspection.
 */
public class AzureJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();

        // 1. Azure AD App Roles ("roles" claim array)
        Object rolesClaim = jwt.getClaims().get("roles");
        if (rolesClaim instanceof List<?> rolesList) {
            for (Object roleObj : rolesList) {
                if (roleObj instanceof String role && !role.isBlank()) {
                    String normalized = normalizeRole(role);
                    if (normalized != null) {
                        authorities.add(new SimpleGrantedAuthority("ROLE_" + normalized));
                    }
                }
            }
        }

        // 2. Azure AD Delegated Scopes ("scp" or "scope" claim string or array)
        Object scpClaim = jwt.getClaims().containsKey("scp")
            ? jwt.getClaims().get("scp")
            : jwt.getClaims().get("scope");
        if (scpClaim instanceof String scpString) {
            for (String scope : scpString.split(" ")) {
                if (!scope.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority("SCOPE_" + scope));
                }
            }
        } else if (scpClaim instanceof List<?> scpList) {
            for (Object scopeObj : scpList) {
                if (scopeObj instanceof String scope && !scope.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority("SCOPE_" + scope));
                }
            }
        }

        String subject = jwt.getSubject() != null ? jwt.getSubject() : "user";
        return new JwtAuthenticationToken(jwt, authorities, subject);
    }

    static String normalizeRole(String role) {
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
