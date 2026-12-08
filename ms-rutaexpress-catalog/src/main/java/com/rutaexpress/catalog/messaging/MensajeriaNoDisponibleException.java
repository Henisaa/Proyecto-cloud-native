package com.rutaexpress.catalog.messaging;

/** El broker no confirmó la publicación de un evento. Es recuperable: se reintenta de forma acotada. */
public class MensajeriaNoDisponibleException extends RuntimeException {

    public MensajeriaNoDisponibleException(String mensaje) {
        super(mensaje);
    }

    public MensajeriaNoDisponibleException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
