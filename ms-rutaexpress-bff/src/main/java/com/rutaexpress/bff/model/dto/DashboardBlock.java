package com.rutaexpress.bff.model.dto;

/** Un bloque del panel: si el servicio que lo alimenta no responde, solo ese bloque queda como no disponible. */
public record DashboardBlock(
        boolean available,
        Object data,
        String message
) {
    public static DashboardBlock available(Object data) {
        return new DashboardBlock(true, data, null);
    }

    public static DashboardBlock unavailable(String message) {
        return new DashboardBlock(false, null, message);
    }
}
