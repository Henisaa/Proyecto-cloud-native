package com.rutaexpress.bff.model.dto;

import java.util.Map;

/** Estado de cada servicio: solo nombre y UP/DOWN. No expone URLs ni detalles internos. */
public record GatewayHealthDto(
        String service,
        String status,
        boolean azureIdaasConfigured,
        Map<String, String> services
) {
    public GatewayHealthDto {
        if (service == null) {
            service = "ms-rutaexpress-bff";
        }
        if (status == null) {
            status = "UP";
        }
        if (services == null) {
            services = Map.of();
        }
    }

    public GatewayHealthDto(boolean azureIdaasConfigured, Map<String, String> services) {
        this("ms-rutaexpress-bff", "UP", azureIdaasConfigured, services);
    }
}
