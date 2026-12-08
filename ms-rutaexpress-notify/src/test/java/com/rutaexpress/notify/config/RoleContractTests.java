package com.rutaexpress.notify.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RoleContractTests {

	@Test
	void aceptaSoloRolesYAliasDelCasoSinConvertirScopesEnRoles() {
		Map<String, String> valid = Map.of(
			" Admin ", "ADMIN",
			"role_operador", "DESPACHADOR",
			"Operador del dominio", "DESPACHADOR",
			"Cliente del dominio", "CLIENTE",
			"Auditor", "AUDITOR"
		);
		for (Map.Entry<String, String> entry : valid.entrySet()) {
			assertEquals(entry.getValue(), SecurityConfig.normalizeRole(entry.getKey()));
		}
		for (String raw : List.of("INVENTADO", "SCOPE_ADMIN", "access_as_user", "")) {
			assertNull(SecurityConfig.normalizeRole(raw));
		}
	}
}
