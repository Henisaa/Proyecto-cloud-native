package com.rutaexpress.notify;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
	properties = {
		"rutaexpress.security.enabled=true",
		"spring.rabbitmq.listener.simple.auto-startup=false",
		"management.health.rabbit.enabled=false",
		"management.health.redis.enabled=false",
		"management.health.mail.enabled=false",
	}
)
@AutoConfigureMockMvc
class SecurityTests {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void healthQuedaPublicoParaLasSondasDeEc2() throws Exception {
		mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
	}

	@Test
	void prometheusExigeTokenDelIdaas() throws Exception {
		mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
	}

	@Test
	void prometheusRechazaUnRolSinPermiso() throws Exception {
		mockMvc.perform(get("/actuator/prometheus").header(AUTHORIZATION, "Bearer operator"))
			.andExpect(status().isForbidden());
	}

	@Test
	void prometheusPermiteAlRolAdmin() throws Exception {
		mockMvc.perform(get("/actuator/prometheus").header(AUTHORIZATION, "Bearer admin"))
			.andExpect(status().isOk());
	}
}
