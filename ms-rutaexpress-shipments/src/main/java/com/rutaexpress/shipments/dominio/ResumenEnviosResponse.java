package com.rutaexpress.shipments.dominio;

import java.util.List;
import java.util.Map;

public record ResumenEnviosResponse(
        long total,
        Map<String, Long> byStatus,
        Map<String, Long> byCapacity,
        List<EnvioResponse> recent
) {
}
