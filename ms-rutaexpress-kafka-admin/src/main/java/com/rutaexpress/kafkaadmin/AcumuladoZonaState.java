package com.rutaexpress.kafkaadmin;

public record AcumuladoZonaState(
    String zone,
    Long totalShipments,
    Integer totalPackages,
    Double totalWeightKg,
    Double totalRevenue,
    String lastStatus,
    String updatedAt
) {
    public AcumuladoZonaState {
        if (totalShipments == null) totalShipments = 0L;
        if (totalPackages == null) totalPackages = 0;
        if (totalWeightKg == null) totalWeightKg = 0.0;
        if (totalRevenue == null) totalRevenue = 0.0;
    }
}
