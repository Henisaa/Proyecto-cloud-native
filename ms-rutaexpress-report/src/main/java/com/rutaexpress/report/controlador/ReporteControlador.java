package com.rutaexpress.report.controlador;

import com.rutaexpress.report.dominio.EstadoConteo;
import com.rutaexpress.report.dominio.KpisRespuesta;
import com.rutaexpress.report.dominio.ServicioConteo;
import com.rutaexpress.report.dominio.TopServicioRespuesta;
import com.rutaexpress.report.repositorio.ReporteEnvioRepositorio;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/report")
@Tag(name = "Reportes y KPIs", description = "Endpoints de analítica de envíos y métricas operacionales de RutaExpress")
public class ReporteControlador {

    private final ReporteEnvioRepositorio repositorio;

    public ReporteControlador(ReporteEnvioRepositorio repositorio) {
        this.repositorio = repositorio;
    }

    @GetMapping("/kpis")
    @Operation(summary = "Obtener KPIs operacionales", description = "Calcula envíos totales, envíos por hora, lead time promedio y distribución de estados")
    @Cacheable(value = {"kpis"}, key = "#range.toLowerCase()")
    public ResponseEntity<KpisRespuesta> obtenerKpis(
            @RequestParam(defaultValue = "last24h") String range
    ) {
        RangoResuelto rango = resolverRango(range);
        long total = repositorio.countByCreatedAtGreaterThanEqual(rango.since());
        double enviosPorHora = rango.hours() > 0 ? redondear((double) total / rango.hours()) : 0.0;
        Double avgLeadTime = repositorio.findAverageLeadTimeSince(rango.since());
        double leadTimePromedio = redondear(avgLeadTime != null ? avgLeadTime : 0.0);

        Map<String, Long> estados = new LinkedHashMap<>();
        for (EstadoConteo item : repositorio.countShipmentsByStatusSince(rango.since())) {
            estados.put(item.status(), item.count());
        }

        KpisRespuesta respuesta = new KpisRespuesta(
                range,
                total,
                enviosPorHora,
                leadTimePromedio,
                estados
        );
        return ResponseEntity.ok(respuesta);
    }

    @GetMapping("/top-services")
    @Operation(summary = "Obtener servicios más demandados", description = "Lista los tipos de servicio ordenados por volumen con su porcentaje de uso")
    @Cacheable(value = {"top-services"}, key = "#range.toLowerCase()")
    public ResponseEntity<List<TopServicioRespuesta>> obtenerTopServicios(
            @RequestParam(defaultValue = "last7d") String range
    ) {
        RangoResuelto rango = resolverRango(range);
        long total = repositorio.countByCreatedAtGreaterThanEqual(rango.since());
        List<ServicioConteo> servicios = repositorio.countShipmentsByServiceSince(rango.since());

        List<TopServicioRespuesta> respuesta = servicios.stream()
                .map(item -> {
                    double porcentaje = total > 0 ? redondear(((double) item.count() / (double) total) * 100.0) : 0.0;
                    return new TopServicioRespuesta(
                            item.serviceType(),
                            item.count(),
                            porcentaje
                    );
                })
                .toList();
        return ResponseEntity.ok(respuesta);
    }

    private RangoResuelto resolverRango(String range) {
        OffsetDateTime ahora = OffsetDateTime.now();
        return switch (range.toLowerCase(Locale.ROOT)) {
            case "last1h" -> new RangoResuelto(ahora.minusHours(1), 1.0);
            case "last24h" -> new RangoResuelto(ahora.minusHours(24), 24.0);
            case "last7d" -> new RangoResuelto(ahora.minusDays(7), 7.0 * 24.0);
            case "last30d" -> new RangoResuelto(ahora.minusDays(30), 30.0 * 24.0);
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "range inválido: use last1h, last24h, last7d o last30d"
            );
        };
    }

    private double redondear(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }

    private record RangoResuelto(OffsetDateTime since, double hours) {
    }
}
