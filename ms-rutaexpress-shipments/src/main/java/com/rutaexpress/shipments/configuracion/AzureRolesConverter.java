package com.rutaexpress.shipments.configuracion;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.ArrayList;
import java.util.List;

public class AzureRolesConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();

        Object rolesClaim = jwt.getClaims().get("roles");
        if (rolesClaim instanceof List<?> list) {
            for (Object role : list) {
                if (role instanceof String s && !s.isBlank()) {
                    String normalized = normalizeRole(s);
                    if (normalized != null) {
                        authorities.add(new SimpleGrantedAuthority("ROLE_" + normalized));
                    }
                }
            }
        }

        Object scpClaim = jwt.getClaims().get("scp") != null
                ? jwt.getClaims().get("scp")
                : jwt.getClaims().get("scope");
        if (scpClaim instanceof String s) {
            for (String scope : s.split(" ")) {
                if (!scope.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority("SCOPE_" + scope));
                }
            }
        } else if (scpClaim instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String s && !s.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority("SCOPE_" + s));
                }
            }
        }

        // El nombre del actor es legible (correo o nombre), no el sub opaco del token.
        return new JwtAuthenticationToken(jwt, authorities, Actor.nombreLegible(jwt.getClaims(), jwt.getSubject()));
    }

    public static String normalizeRole(String role) {
        if (role == null) {
            return null;
        }
        String value = role.trim().toUpperCase();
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
