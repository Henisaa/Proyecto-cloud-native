package com.rutaexpress.report.configuracion;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RoleContractTests {

    @Test
    @DisplayName("acepta solo roles y alias del caso sin convertir scopes en roles")
    void aceptaSoloRolesYAliasDelCasoSinConvertirScopesEnRoles() {
        Map<String, String> casos = Map.of(
                " Admin ", "ADMIN",
                "role_operador", "DESPACHADOR",
                "Operador del dominio", "DESPACHADOR",
                "Cliente del dominio", "CLIENTE",
                "Auditor", "AUDITOR"
        );
        for (Map.Entry<String, String> entry : casos.entrySet()) {
            assertEquals(entry.getValue(), SeguridadConfig.normalizeRole(entry.getKey()));
        }
        for (String raw : List.of("INVENTADO", "SCOPE_ADMIN", "access_as_user", "")) {
            assertNull(SeguridadConfig.normalizeRole(raw));
        }
    }
}
