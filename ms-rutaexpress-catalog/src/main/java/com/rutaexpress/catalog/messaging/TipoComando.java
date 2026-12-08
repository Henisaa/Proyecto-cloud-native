package com.rutaexpress.catalog.messaging;

/** Tipo de comando que principal envía a catalog por la cola de comandos. */
public enum TipoComando {
    RESERVAR,
    LIBERAR
}
