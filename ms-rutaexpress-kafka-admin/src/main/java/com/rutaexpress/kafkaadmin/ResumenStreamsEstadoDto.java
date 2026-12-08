package com.rutaexpress.kafkaadmin;

import java.util.List;
import java.util.Map;

public record ResumenStreamsEstadoDto(
    String applicationId,
    String inputTopic,
    String streamsState,
    String topologyDescription,
    long totalProcessed,
    Map<String, Long> branchCounts,
    Map<String, Long> countsByService,
    Map<String, Long> countsByStatus,
    List<AcumuladoZonaState> reducedByZone,
    List<VentanaConteoDto> tumblingWindowsByZone,
    List<VentanaConteoDto> hoppingWindowsByService,
    List<EventoEnvioStream> recentAlertsAndFiltered
) {
}
