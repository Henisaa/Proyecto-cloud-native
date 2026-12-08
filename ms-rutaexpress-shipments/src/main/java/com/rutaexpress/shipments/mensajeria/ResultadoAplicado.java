package com.rutaexpress.shipments.mensajeria;

import com.rutaexpress.shipments.dominio.Envio;

public record ResultadoAplicado(
        AccionPosterior accion,
        Envio envio,
        String eventId
) {
    public ResultadoAplicado(AccionPosterior accion) {
        this(accion, null, "");
    }
}
