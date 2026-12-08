package com.rutaexpress.bff.config;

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
 * Extrae roles de Azure AD (claim 'roles') y scopes ('scp') normalizándolos a GrantedAuthority
 */
public class AzureJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();

        // 1. Roles asignados en Azure AD App Registration (claim 'roles')
        Object rolesClaim = jwt.getClaims().get("roles");
        if (rolesClaim instanceof List<?> rolesList) {
            for (Object item : rolesList) {
                if (item instanceof String role && !role.isBlank()) {
                    String normalized = normalizeRole(role);
                    if (normalized != null) {
                        authorities.add(new SimpleGrantedAuthority("ROLE_" + normalized));
                    }
                }
            }
        }

        // 2. Scopes delegados (claim 'scp' o 'scope')
        Object scpClaim = jwt.getClaims().get("scp");
        if (scpClaim == null) {
            scpClaim = jwt.getClaims().get("scope");
        }
        if (scpClaim instanceof String scpString) {
            for (String scope : scpString.split(" ")) {
                if (!scope.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority("SCOPE_" + scope.trim()));
                }
            }
        } else if (scpClaim instanceof List<?> scpList) {
            for (Object item : scpList) {
                if (item instanceof String scope) {
                    authorities.add(new SimpleGrantedAuthority("SCOPE_" + scope.trim()));
                }
            }
        }

        String principalName = firstNonNull(
                jwt.getClaimAsString("preferred_username"),
                jwt.getClaimAsString("upn"),
                jwt.getClaimAsString("name"),
                jwt.getSubject(),
                "usuario-rutaexpress"
        );

        return new JwtAuthenticationToken(jwt, authorities, principalName);
    }

    public static String normalizeRole(String role) {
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

    private static String firstNonNull(String... values) {
        for (String v : values) {
            if (v != null) {
                return v;
            }
        }
        return null;
    }
}
