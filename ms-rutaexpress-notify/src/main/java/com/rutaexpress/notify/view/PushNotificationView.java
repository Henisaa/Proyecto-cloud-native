package com.rutaexpress.notify.view;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.Notification;
import com.rutaexpress.notify.config.NotificationProperties;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class PushNotificationView {

	private final FirebaseMessaging messaging;

	public PushNotificationView(NotificationProperties properties) {
		String credentialsPath = properties.getFirebase().getCredentialsPath();
		if (credentialsPath != null && !credentialsPath.isBlank()) {
			this.messaging = initializeFirebase(Path.of(credentialsPath));
		} else {
			this.messaging = null;
		}
	}

	public void send(String shipmentId, String deviceToken, String title, String body) {
		if (messaging == null) {
			throw new IllegalStateException("Firebase no está configurado: defina FIREBASE_CREDENTIALS_PATH");
		}
		try {
			messaging.send(
				Message.builder()
					.setToken(deviceToken)
					.setNotification(Notification.builder().setTitle(title).setBody(body).build())
					.putData("shipmentId", shipmentId)
					.build()
			);
		} catch (FirebaseMessagingException exception) {
			throw new IllegalStateException("No se pudo enviar la notificación push", exception);
		}
	}

	private FirebaseMessaging initializeFirebase(Path credentialsPath) {
		List<FirebaseApp> apps = FirebaseApp.getApps();
		FirebaseApp app;
		if (!apps.isEmpty()) {
			app = apps.getFirst();
		} else {
			try (InputStream stream = Files.newInputStream(credentialsPath)) {
				app = FirebaseApp.initializeApp(
					FirebaseOptions.builder().setCredentials(GoogleCredentials.fromStream(stream)).build()
				);
			} catch (IOException ex) {
				throw new UncheckedIOException("No se pudieron cargar las credenciales de Firebase", ex);
			}
		}
		return FirebaseMessaging.getInstance(app);
	}
}
