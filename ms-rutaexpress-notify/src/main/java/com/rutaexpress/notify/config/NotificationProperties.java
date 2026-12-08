package com.rutaexpress.notify.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("rutaexpress.notify")
public class NotificationProperties {

	@NotBlank
	@Email
	private String from = "";

	@Valid
	private Retry retry = new Retry();

	private Duration idempotencyTtl = Duration.ofDays(7);

	@Valid
	private Firebase firebase = new Firebase();

	public NotificationProperties() {
	}

	public String getFrom() {
		return from;
	}

	public void setFrom(String from) {
		this.from = from;
	}

	public Retry getRetry() {
		return retry;
	}

	public void setRetry(Retry retry) {
		this.retry = retry;
	}

	public Duration getIdempotencyTtl() {
		return idempotencyTtl;
	}

	public void setIdempotencyTtl(Duration idempotencyTtl) {
		this.idempotencyTtl = idempotencyTtl;
	}

	public Firebase getFirebase() {
		return firebase;
	}

	public void setFirebase(Firebase firebase) {
		this.firebase = firebase;
	}

	public static class Retry {

		@Min(1)
		private int maxAttempts = 3;

		@Min(0)
		private long initialInterval = 1_000L;

		private double multiplier = 2.0;

		@Min(0)
		private long maxInterval = 10_000L;

		public Retry() {
		}

		public int getMaxAttempts() {
			return maxAttempts;
		}

		public void setMaxAttempts(int maxAttempts) {
			this.maxAttempts = maxAttempts;
		}

		public long getInitialInterval() {
			return initialInterval;
		}

		public void setInitialInterval(long initialInterval) {
			this.initialInterval = initialInterval;
		}

		public double getMultiplier() {
			return multiplier;
		}

		public void setMultiplier(double multiplier) {
			this.multiplier = multiplier;
		}

		public long getMaxInterval() {
			return maxInterval;
		}

		public void setMaxInterval(long maxInterval) {
			this.maxInterval = maxInterval;
		}

		public long delayBefore(int attempt) {
			return Math.min(maxInterval, (long) (initialInterval * Math.pow(multiplier, attempt)));
		}
	}

	public static class Firebase {

		private String credentialsPath = "";

		public Firebase() {
		}

		public String getCredentialsPath() {
			return credentialsPath;
		}

		public void setCredentialsPath(String credentialsPath) {
			this.credentialsPath = credentialsPath;
		}
	}
}
