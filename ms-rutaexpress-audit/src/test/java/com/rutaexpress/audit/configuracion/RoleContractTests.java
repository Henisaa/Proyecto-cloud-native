package com.rutaexpress.audit.configuracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RoleContractTests {

    @Test
    @DisplayName("acepta solo roles y alias del caso sin convertir scopes en roles")
    void aceptaSoloRolesYAliasDelCasoSinConvertirScopesEnRoles() {
        Map<String, String> valid = Map.of(
                " Admin ", "ADMIN",
                "role_operador", "DESPACHADOR",
                "Operador del dominio", "DESPACHADOR",
                "Cliente del dominio", "CLIENTE",
                "Auditor", "AUDITOR"
        );
        valid.forEach((raw, expected) -> assertEquals(expected, SeguridadConfig.normalizeRole(raw)));

        for (String raw : List.of("INVENTADO", "SCOPE_ADMIN", "access_as_user", "")) {
            assertNull(SeguridadConfig.normalizeRole(raw));
        }
    }
}
