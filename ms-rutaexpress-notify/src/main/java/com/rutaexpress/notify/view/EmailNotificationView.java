package com.rutaexpress.notify.view;

import com.rutaexpress.notify.config.NotificationProperties;
import com.rutaexpress.notify.model.EmailNotification;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

@Component
public class EmailNotificationView {

	private final JavaMailSender mailSender;
	private final NotificationProperties properties;

	public EmailNotificationView(JavaMailSender mailSender, NotificationProperties properties) {
		this.mailSender = mailSender;
		this.properties = properties;
	}

	public void send(EmailNotification notification) {
		SimpleMailMessage email = new SimpleMailMessage();
		email.setFrom(properties.getFrom());
		email.setTo(notification.recipientEmail());
		email.setSubject(notification.subject());
		email.setText(
			"Hola " + notification.recipientName() + ",\n\n"
				+ notification.message() + "\n\nEnvío: " + notification.shipmentId()
		);
		mailSender.send(email);
	}

	public void sendAttachment(String recipient, String subject, String body, String fileName, byte[] bytes) {
		try {
			MimeMessage email = mailSender.createMimeMessage();
			MimeMessageHelper helper = new MimeMessageHelper(email, true, StandardCharsets.UTF_8.name());
			helper.setFrom(properties.getFrom());
			helper.setTo(recipient);
			helper.setSubject(subject);
			helper.setText(body);
			helper.addAttachment(fileName, new ByteArrayResource(bytes));
			mailSender.send(email);
		} catch (MessagingException ex) {
			throw new MailPreparationException("No se pudo preparar el correo con adjunto", ex);
		}
	}
}
