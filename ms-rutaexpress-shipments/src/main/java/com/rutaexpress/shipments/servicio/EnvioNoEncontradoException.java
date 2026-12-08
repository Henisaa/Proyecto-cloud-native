package com.rutaexpress.shipments.servicio;

public class EnvioNoEncontradoException extends RuntimeException {

    public EnvioNoEncontradoException(String mensaje) {
        super(mensaje);
    }
}
