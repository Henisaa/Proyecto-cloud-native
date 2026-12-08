package com.rutaexpress.notify.model;

import jakarta.validation.constraints.NotBlank;

public record EmailNotification(
	@NotBlank String shipmentId,
	String recipientEmail,
	@NotBlank String recipientName,
	@NotBlank String subject,
	@NotBlank String message,
	String deviceToken
) {
	public boolean hasEmail() {
		return recipientEmail != null && !recipientEmail.isBlank();
	}

	public boolean hasDeviceToken() {
		return deviceToken != null && !deviceToken.isBlank();
	}
}
