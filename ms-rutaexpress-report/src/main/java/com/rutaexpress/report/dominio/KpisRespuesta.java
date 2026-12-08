package com.rutaexpress.report.dominio;

import java.util.Map;

public record KpisRespuesta(
        String range,
        long totalShipments,
        double shipmentsPerHour,
        double avgLeadTimeMinutes,
        Map<String, Long> activeShipmentsByStatus
) {
}
