package com.rutaexpress.kafkaadmin;

public record SimulacionEnvioRequest(
    String shipmentId,
    String serviceType,
    String status,
    String zone,
    Double weightKg,
    Integer packagesCount,
    Double price
) {
    public SimulacionEnvioRequest {
        if (serviceType == null) serviceType = "EXPRESS";
        if (status == null) status = "EN_TRANSITO";
        if (zone == null) zone = "NORTE";
        if (weightKg == null) weightKg = 14.5;
        if (packagesCount == null) packagesCount = 3;
        if (price == null) price = 18500.0;
    }

    public SimulacionEnvioRequest() {
        this(null, "EXPRESS", "EN_TRANSITO", "NORTE", 14.5, 3, 18500.0);
    }
}
