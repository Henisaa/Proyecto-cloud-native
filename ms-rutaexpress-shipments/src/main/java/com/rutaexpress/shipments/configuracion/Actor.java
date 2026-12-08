package com.rutaexpress.shipments.configuracion;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Usuario autenticado que ejecuta la operación.
 *  - nombre: texto legible para eventos y auditoría (preferred_username, name o sub).
 *  - oid: identificador estable en Entra ID; es lo que se usa para decidir de quién es un envío.
 *  - email: solo para mostrar; Microsoft advierte que preferred_username puede cambiar y no debe autorizar.
 */
public record Actor(
        String nombre,
        String oid,
        String email,
        Set<String> roles
) {
    private static final Set<String> ROLES_INTERNOS = Set.of("ADMIN", "DESPACHADOR");

    /** Un cliente que no tiene ningún rol interno solo puede ver y operar sus propios envíos. */
    public boolean isSoloCliente() {
        return roles.contains("CLIENTE") && roles.stream().noneMatch(ROLES_INTERNOS::contains);
    }

    public static Actor actual() {
        Authentication autenticacion = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacion == null) {
            return new Actor("LOCAL", null, null, Set.of());
        }
        Set<String> roles = autenticacion.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a != null && a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .collect(Collectors.toSet());

        if (autenticacion instanceof JwtAuthenticationToken jwtAuth) {
            Map<String, Object> claims = jwtAuth.getToken().getClaims();
            Object correoObj = claims.get("email") != null ? claims.get("email") : claims.get("preferred_username");
            String correo = correoObj instanceof String s ? s : null;
            String oid = claims.get("oid") instanceof String s ? s : null;
            return new Actor(
                    nombreLegible(claims, jwtAuth.getToken().getSubject()),
                    oid,
                    correo,
                    roles
            );
        }
        String name = autenticacion.getName();
        return new Actor(name != null ? name : "LOCAL", null, null, roles);
    }

    /** preferred_username (correo), luego name; el sub es un identificador opaco y es el último recurso. */
    public static String nombreLegible(Map<String, Object> claims, String subject) {
        Object preferred = claims.get("preferred_username");
        if (preferred instanceof String s && !s.isBlank()) {
            return s;
        }
        Object name = claims.get("name");
        if (name instanceof String s && !s.isBlank()) {
            return s;
        }
        return subject != null ? subject : "usuario";
    }
}
