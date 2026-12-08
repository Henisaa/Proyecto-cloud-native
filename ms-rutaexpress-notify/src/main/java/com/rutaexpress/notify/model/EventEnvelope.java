package com.rutaexpress.notify.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;

public record EventEnvelope<T>(
	@NotBlank String type,
	@NotBlank String eventId,
	@NotNull Instant timestamp,
	@NotBlank String traceId,
	@NotBlank String correlationId,
	@NotNull T payload
) {
}
