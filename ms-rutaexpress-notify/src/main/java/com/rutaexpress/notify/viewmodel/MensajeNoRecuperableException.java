package com.rutaexpress.notify.viewmodel;

/** Mensaje que no puede procesarse aunque se reintente (formato, datos o routing key inválidos). */
public class MensajeNoRecuperableException extends RuntimeException {

	public MensajeNoRecuperableException(String mensaje) {
		super(mensaje);
	}

	public MensajeNoRecuperableException(String mensaje, Throwable causa) {
		super(mensaje, causa);
	}
}
