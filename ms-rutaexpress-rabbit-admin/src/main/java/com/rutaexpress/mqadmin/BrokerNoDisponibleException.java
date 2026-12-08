package com.rutaexpress.mqadmin;

/** Ningún nodo RabbitMQ responde o el broker rechazó la operación técnica. Se responde 503. */
public class BrokerNoDisponibleException extends RuntimeException {

    public BrokerNoDisponibleException(String mensaje) {
        super(mensaje);
    }

    public BrokerNoDisponibleException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
