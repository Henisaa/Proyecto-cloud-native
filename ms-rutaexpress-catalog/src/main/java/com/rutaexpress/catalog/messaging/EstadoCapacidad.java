package com.rutaexpress.catalog.messaging;

/** Resultado de un comando de capacidad; se publica como evento catalog.capacity.* en el exchange de eventos. */
public enum EstadoCapacidad {
    RESERVADA,
    RECHAZADA,
    LIBERADA
}
