package com.rutaexpress.bff.model.dto;

import java.time.Instant;
import java.util.List;

public record UserProfileDto(
        String userId,
        String username,
        String name,
        String email,
        List<String> roles,
        List<String> scopes,
        String tenantId,
        Instant authenticatedAt
) {
    public UserProfileDto {
        if (roles == null) {
            roles = List.of();
        }
        if (scopes == null) {
            scopes = List.of();
        }
        if (authenticatedAt == null) {
            authenticatedAt = Instant.now();
        }
    }

    public UserProfileDto(
            String userId,
            String username,
            String name,
            String email,
            List<String> roles,
            List<String> scopes,
            String tenantId
    ) {
        this(userId, username, name, email, roles, scopes, tenantId, Instant.now());
    }
}
