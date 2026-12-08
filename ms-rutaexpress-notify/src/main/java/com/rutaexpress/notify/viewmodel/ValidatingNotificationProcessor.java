package com.rutaexpress.notify.viewmodel;

import com.rutaexpress.notify.model.ClaimResult;
import com.rutaexpress.notify.model.EventEnvelope;
import com.rutaexpress.notify.model.IdempotencyStore;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;

public abstract class ValidatingNotificationProcessor {

	private final Validator validator;
	private final IdempotencyStore idempotencyStore;

	protected ValidatingNotificationProcessor(Validator validator, IdempotencyStore idempotencyStore) {
		this.validator = validator;
		this.idempotencyStore = idempotencyStore;
	}

	protected <T> void processOnce(EventEnvelope<T> envelope, Consumer<T> action) {
		Set<ConstraintViolation<?>> violations = new LinkedHashSet<>(validator.validate(envelope));
		if (envelope.payload() != null) {
			violations.addAll(validator.validate(envelope.payload()));
		}
		if (!violations.isEmpty()) {
			throw new ConstraintViolationException(violations);
		}
		ClaimResult claimResult = idempotencyStore.claim(envelope.eventId());
		if (claimResult == ClaimResult.DUPLICATE) {
			return;
		}
		if (claimResult == ClaimResult.IN_PROGRESS) {
			throw new EventoEnProcesoException(envelope.eventId());
		}
		try {
			action.accept(envelope.payload());
			idempotencyStore.complete(envelope.eventId());
		} catch (RuntimeException exception) {
			idempotencyStore.release(envelope.eventId());
			throw exception;
		}
	}
}
