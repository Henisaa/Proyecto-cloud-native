package com.rutaexpress.shipments.mensajeria;

/** Qué debe hacer el consumidor después de aplicar un resultado de capacidad (fuera de la transacción). */
public enum AccionPosterior {
    NINGUNA,
    COMPENSAR,
    NOTIFICAR_RECHAZO
}
