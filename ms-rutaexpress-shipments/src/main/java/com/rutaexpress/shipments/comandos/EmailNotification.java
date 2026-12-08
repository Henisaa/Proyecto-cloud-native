package com.rutaexpress.shipments.comandos;

public record EmailNotification(
        String shipmentId,
        String recipientEmail,
        String recipientName,
        String subject,
        String message,
        String deviceToken
) {
    public EmailNotification(
            String shipmentId,
            String recipientEmail,
            String recipientName,
            String subject,
            String message
    ) {
        this(shipmentId, recipientEmail, recipientName, subject, message, null);
    }
}
