package com.rutaexpress.kafkaadmin;

public record SimulacionErrorRequest(
    String scenario,
    String messageId,
    String orderId,
    String customerEmail,
    Integer packages,
    Double amount
) {
    public SimulacionErrorRequest {
        if (scenario == null) scenario = "valido";
    }

    public SimulacionErrorRequest() {
        this("valido", null, null, null, null, null);
    }

    public SimulacionErrorRequest(String scenario) {
        this(scenario, null, null, null, null, null);
    }

    public SimulacionErrorRequest withScenario(String newScenario) {
        return new SimulacionErrorRequest(newScenario, messageId, orderId, customerEmail, packages, amount);
    }
}
