package com.rutaexpress.notify.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Nombres centralizados de la topología RabbitMQ que usa notify (prefijo app.rabbit en application.properties).
 * Los mismos nombres se declaran en los demás microservicios; ninguna clase los escribe a mano.
 */
@ConfigurationProperties("app.rabbit")
public class RabbitNombres {

	private Exchanges exchanges = new Exchanges();
	private Colas queues = new Colas();
	private Enrutamiento routing = new Enrutamiento();
	private Consumidor consumer = new Consumidor();

	public RabbitNombres() {
	}

	public Exchanges getExchanges() {
		return exchanges;
	}

	public void setExchanges(Exchanges exchanges) {
		this.exchanges = exchanges;
	}

	public Colas getQueues() {
		return queues;
	}

	public void setQueues(Colas queues) {
		this.queues = queues;
	}

	public Enrutamiento getRouting() {
		return routing;
	}

	public void setRouting(Enrutamiento routing) {
		this.routing = routing;
	}

	public Consumidor getConsumer() {
		return consumer;
	}

	public void setConsumer(Consumidor consumer) {
		this.consumer = consumer;
	}

	public static class Exchanges {

		private String events = "ex.rutaexpress.events";
		private String deadLetter = "ex.rutaexpress.dlx";

		public Exchanges() {
		}

		public String getEvents() {
			return events;
		}

		public void setEvents(String events) {
			this.events = events;
		}

		public String getDeadLetter() {
			return deadLetter;
		}

		public void setDeadLetter(String deadLetter) {
			this.deadLetter = deadLetter;
		}
	}

	public static class Colas {

		private Cola notification = new Cola(
			"q.rutaexpress.notification",
			"q.rutaexpress.notification.dlq",
			"notification",
			List.of("notification.#")
		);

		public Colas() {
		}

		public Cola getNotification() {
			return notification;
		}

		public void setNotification(Cola notification) {
			this.notification = notification;
		}
	}

	/** name: cola; dlq: su DLQ; deadLetterKey: clave con la que la cola envía sus rechazos al DLX; bindings: patrones del topic. */
	public static class Cola {

		private String name = "";
		private String dlq = "";
		private String deadLetterKey = "";
		private List<String> bindings = List.of();

		public Cola() {
		}

		public Cola(String name, String dlq, String deadLetterKey, List<String> bindings) {
			this.name = name;
			this.dlq = dlq;
			this.deadLetterKey = deadLetterKey;
			this.bindings = bindings;
		}

		public String getName() {
			return name;
		}

		public void setName(String name) {
			this.name = name;
		}

		public String getDlq() {
			return dlq;
		}

		public void setDlq(String dlq) {
			this.dlq = dlq;
		}

		public String getDeadLetterKey() {
			return deadLetterKey;
		}

		public void setDeadLetterKey(String deadLetterKey) {
			this.deadLetterKey = deadLetterKey;
		}

		public List<String> getBindings() {
			return bindings;
		}

		public void setBindings(List<String> bindings) {
			this.bindings = bindings;
		}
	}

	public static class Enrutamiento {

		private String notificationEmail = "notification.email.send";
		private String notificationTicket = "notification.warehouse.ticket";
		private String notificationLabel = "notification.label.generate";

		public Enrutamiento() {
		}

		public String getNotificationEmail() {
			return notificationEmail;
		}

		public void setNotificationEmail(String notificationEmail) {
			this.notificationEmail = notificationEmail;
		}

		public String getNotificationTicket() {
			return notificationTicket;
		}

		public void setNotificationTicket(String notificationTicket) {
			this.notificationTicket = notificationTicket;
		}

		public String getNotificationLabel() {
			return notificationLabel;
		}

		public void setNotificationLabel(String notificationLabel) {
			this.notificationLabel = notificationLabel;
		}
	}

	public static class Consumidor {

		/** Mensajes no confirmados que el broker entrega a la vez a un consumidor (QoS). */
		private int prefetch = 10;

		public Consumidor() {
		}

		public int getPrefetch() {
			return prefetch;
		}

		public void setPrefetch(int prefetch) {
			this.prefetch = prefetch;
		}
	}
}
