package com.rutaexpress.shipments.mensajeria;

/** Mensaje que no puede procesarse aunque se reintente (formato, datos o routing key inválidos). Va a la DLQ sin reintentos. */
public class MensajeNoRecuperableException extends RuntimeException {

    public MensajeNoRecuperableException(String mensaje) {
        super(mensaje);
    }

    public MensajeNoRecuperableException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
