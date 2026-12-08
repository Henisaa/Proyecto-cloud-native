package com.rutaexpress.notify.model;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record ShippingLabel(
	@NotBlank String shipmentId,
	@NotBlank @Email String warehouseEmail,
	@NotBlank String recipientName,
	@NotBlank String recipientAddress,
	@NotBlank String trackingCode
) {
}
