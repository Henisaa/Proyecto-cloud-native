package com.rutaexpress.shipments.mensajeria;

/**
 * El broker no confirmó una publicación hecha dentro de una operación. Se responde 503 y la transacción
 * se revierte: el envío no cambia de estado si el mensaje asociado no pudo confirmarse.
 */
public class MensajeriaNoDisponibleException extends RuntimeException {

    public MensajeriaNoDisponibleException(String mensaje) {
        super(mensaje);
    }

    public MensajeriaNoDisponibleException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
