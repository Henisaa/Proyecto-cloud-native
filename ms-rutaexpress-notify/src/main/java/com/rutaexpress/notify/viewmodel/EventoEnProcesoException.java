package com.rutaexpress.notify.viewmodel;

/** Otro intento tiene el evento "processing": es recuperable, el consumidor reintenta con espera. */
public class EventoEnProcesoException extends RuntimeException {

	public EventoEnProcesoException(String eventId) {
		super("El evento " + eventId + " figura en proceso; se reintentará");
	}
}
