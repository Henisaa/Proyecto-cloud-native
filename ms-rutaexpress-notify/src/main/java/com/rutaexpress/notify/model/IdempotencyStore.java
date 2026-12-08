package com.rutaexpress.notify.model;

public interface IdempotencyStore {

	ClaimResult claim(String eventId);

	void complete(String eventId);

	void release(String eventId);
}
