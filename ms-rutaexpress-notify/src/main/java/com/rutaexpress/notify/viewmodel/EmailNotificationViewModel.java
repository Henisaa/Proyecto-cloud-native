package com.rutaexpress.notify.viewmodel;

import com.rutaexpress.notify.model.EmailNotification;
import com.rutaexpress.notify.model.EventEnvelope;
import com.rutaexpress.notify.model.IdempotencyStore;
import com.rutaexpress.notify.view.EmailNotificationView;
import com.rutaexpress.notify.view.PushNotificationView;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;

@Service
public class EmailNotificationViewModel extends ValidatingNotificationProcessor {

	private final EmailNotificationView emailView;
	private final PushNotificationView pushView;

	public EmailNotificationViewModel(
		EmailNotificationView emailView,
		PushNotificationView pushView,
		IdempotencyStore idempotencyStore,
		Validator validator
	) {
		super(validator, idempotencyStore);
		this.emailView = emailView;
		this.pushView = pushView;
	}

	public void notifyRecipient(EventEnvelope<EmailNotification> event) {
		processOnce(event, notification -> {
			if (!notification.hasEmail() && !notification.hasDeviceToken()) {
				throw new IllegalArgumentException(
					"La notificación debe incluir recipientEmail o deviceToken (eventId=" + event.eventId() + ")"
				);
			}
			if (notification.hasEmail()) {
				emailView.send(notification);
			}
			if (notification.hasDeviceToken()) {
				pushView.send(
					notification.shipmentId(),
					notification.deviceToken() == null ? "" : notification.deviceToken(),
					notification.subject(),
					notification.message()
				);
			}
		});
	}
}
