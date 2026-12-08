package com.rutaexpress.shipments.cliente;

public class ServicioCatalogoNoEncontradoException extends RuntimeException {

    public ServicioCatalogoNoEncontradoException(String mensaje) {
        super(mensaje);
    }
}
