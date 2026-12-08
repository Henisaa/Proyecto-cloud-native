package com.rutaexpress.mqadmin;

/** La operación choca con el estado actual (ya existe, pertenece a la topología protegida). Se responde 409. */
public class ConflictoException extends RuntimeException {

    public ConflictoException(String mensaje) {
        super(mensaje);
    }
}
