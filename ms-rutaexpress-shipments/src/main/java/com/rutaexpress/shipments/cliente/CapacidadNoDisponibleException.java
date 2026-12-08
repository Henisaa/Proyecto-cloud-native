package com.rutaexpress.shipments.cliente;

public class CapacidadNoDisponibleException extends RuntimeException {

    public CapacidadNoDisponibleException(String mensaje) {
        super(mensaje);
    }
}
