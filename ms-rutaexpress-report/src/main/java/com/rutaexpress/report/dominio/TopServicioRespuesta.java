package com.rutaexpress.report.dominio;

public record TopServicioRespuesta(
        String serviceType,
        long totalShipments,
        double percentage
) {
}
