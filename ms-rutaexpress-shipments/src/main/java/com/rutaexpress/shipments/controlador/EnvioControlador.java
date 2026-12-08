package com.rutaexpress.shipments.controlador;

import com.rutaexpress.shipments.dominio.CambiarEstadoRequest;
import com.rutaexpress.shipments.dominio.CrearEnvioRequest;
import com.rutaexpress.shipments.dominio.EnvioResponse;
import com.rutaexpress.shipments.dominio.PaginaResponse;
import com.rutaexpress.shipments.dominio.RegistroAuditoriaResponse;
import com.rutaexpress.shipments.dominio.ResumenEnviosResponse;
import com.rutaexpress.shipments.servicio.EnvioServicio;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/shipments")
@Tag(name = "Envíos", description = "CRUD de envíos, máquina de estados, capacidad y notificaciones")
public class EnvioControlador {

    private final EnvioServicio servicio;

    public EnvioControlador(EnvioServicio servicio) {
        this.servicio = servicio;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    @Operation(summary = "Crear envío (verifica capacidad disponible en catálogo)")
    public EnvioResponse crear(
            @Valid @RequestBody CrearEnvioRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return servicio.crear(request, jwt != null ? jwt.getTokenValue() : null);
    }

    @GetMapping("/audit/resolve/{reference}")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR')")
    public Map<String, String> referenciaAuditoria(@PathVariable String reference) {
        return servicio.referenciaAuditoria(reference);
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    @Operation(summary = "Conteos por estado y por capacidad, y los últimos envíos (un cliente solo ve los suyos)")
    public ResumenEnviosResponse resumen() {
        return servicio.resumen();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    @Operation(summary = "Obtener un envío por id (un cliente solo ve los suyos)")
    public EnvioResponse obtener(@PathVariable String id) {
        return servicio.obtener(id);
    }

    @GetMapping("/{id}/audit")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR')")
    @Operation(summary = "Línea de tiempo del envío según los eventos de RabbitMQ")
    public List<RegistroAuditoriaResponse> auditoria(@PathVariable String id) {
        return servicio.auditoria(id);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    @Operation(summary = "Listar envíos paginados, con filtros de estado, capacidad, fechas y código de seguimiento")
    public PaginaResponse<EnvioResponse> listar(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String capacity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return servicio.listar(status, capacity, from, to, q, page, size);
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR')")
    @Operation(summary = "Cambiar estado del envío (reserva/libera capacidad y dispara eventos y notificaciones)")
    public EnvioResponse cambiarEstado(
            @PathVariable String id,
            @Valid @RequestBody CambiarEstadoRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return servicio.cambiarEstado(id, request.status(), jwt != null ? jwt.getTokenValue() : null);
    }

    @PostMapping("/{id}/capacity/retry")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR')")
    @Operation(summary = "Reintentar la reserva de capacidad de un envío ACEPTADO con capacidad RECHAZADA")
    public EnvioResponse reintentarReserva(@PathVariable String id) {
        return servicio.reintentarReserva(id);
    }
}
