package com.rutaexpress.notify.model;

import com.rutaexpress.notify.config.NotificationProperties;
import java.time.Duration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class RedisIdempotencyStore implements IdempotencyStore {

	private static final String PREFIX = "rutaexpress:notify:event:";
	private static final String PROCESSING = "processing";
	private static final String COMPLETED = "completed";

	/** Si el consumidor muere a mitad de proceso, la marca vence y la reentrega puede procesarse. */
	private static final Duration PROCESSING_TTL = Duration.ofSeconds(60);

	private final StringRedisTemplate redis;
	private final NotificationProperties properties;

	public RedisIdempotencyStore(StringRedisTemplate redis, NotificationProperties properties) {
		this.redis = redis;
		this.properties = properties;
	}

	@Override
	public ClaimResult claim(String eventId) {
		if (tomar(eventId)) {
			return ClaimResult.ACQUIRED;
		}
		String estado = redis.opsForValue().get(key(eventId));
		if (COMPLETED.equals(estado)) {
			return ClaimResult.DUPLICATE;
		}
		// La marca venció entre las dos lecturas: se intenta tomar de nuevo.
		if (estado == null) {
			return tomar(eventId) ? ClaimResult.ACQUIRED : ClaimResult.IN_PROGRESS;
		}
		return ClaimResult.IN_PROGRESS;
	}

	private boolean tomar(String eventId) {
		return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key(eventId), PROCESSING, PROCESSING_TTL));
	}

	@Override
	public void complete(String eventId) {
		redis.opsForValue().set(key(eventId), COMPLETED, properties.getIdempotencyTtl());
	}

	@Override
	public void release(String eventId) {
		redis.delete(key(eventId));
	}

	private String key(String eventId) {
		return PREFIX + eventId;
	}
}
