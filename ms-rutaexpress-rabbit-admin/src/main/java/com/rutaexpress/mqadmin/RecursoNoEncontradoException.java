package com.rutaexpress.mqadmin;

/** El recurso solicitado (cola, exchange, enlace) no existe en el clúster. Se responde 404. */
public class RecursoNoEncontradoException extends RuntimeException {

    public RecursoNoEncontradoException(String mensaje) {
        super(mensaje);
    }
}
