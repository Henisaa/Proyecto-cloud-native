package com.rutaexpress.bff.controller;

import com.rutaexpress.bff.model.dto.DashboardSummaryDto;
import com.rutaexpress.bff.model.dto.GatewayHealthDto;
import com.rutaexpress.bff.model.dto.UserProfileDto;
import com.rutaexpress.bff.service.BffGatewayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/bff")
@Tag(name = "BFF Gateway RutaExpress", description = "Backend For Frontend protegido por Azure AD JWT")
@SecurityRequirement(name = "bearerAuth")
public class BffController {

    private static final Set<String> FILTROS_ENVIOS = Set.of("page", "size", "status", "capacity", "from", "to", "q");

    private final BffGatewayService bffService;

    public BffController(BffGatewayService bffService) {
        this.bffService = bffService;
    }

    @GetMapping("/auth/me")
    @Operation(summary = "Obtener perfil y roles del usuario autenticado vía Azure AD")
    public ResponseEntity<UserProfileDto> getMyProfile(@AuthenticationPrincipal Jwt jwt) {
        UserProfileDto profile = bffService.getUserProfile(jwt);
        return ResponseEntity.ok(profile);
    }

    @GetMapping("/dashboard")
    @Operation(summary = "Panel consolidado según el rol; un servicio caído solo deja no disponible su bloque")
    public ResponseEntity<DashboardSummaryDto> getDashboard(@AuthenticationPrincipal Jwt jwt) {
        DashboardSummaryDto dashboard = bffService.buildDashboard(jwt);
        return ResponseEntity.ok(dashboard);
    }

    @GetMapping("/catalog/services")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    @Operation(summary = "Listar catálogo de servicios disponibles (retransmite a ms-rutaexpress-catalog)")
    public ResponseEntity<Object> getCatalogServices(@AuthenticationPrincipal Jwt jwt) {
        Object response = bffService.fetchCatalogServices(tokenOf(jwt));
        return ResponseEntity.ok(response);
    }

    @GetMapping("/catalog/services/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    @Operation(summary = "Detalle de un servicio con tarifas; las capacidades solo las ven Admin y Despachador")
    public ResponseEntity<Object> getCatalogService(
            @PathVariable long id,
            Authentication authentication,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Object detalle = bffService.fetchCatalogService(id, tokenOf(jwt));
        // Sin seguridad (SECURITY_ENABLED=false) no hay autenticación ni restricción por rol: se muestran las capacidades.
        boolean veCapacidades = authentication == null || authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_DESPACHADOR".equals(a.getAuthority()));
        if (!veCapacidades && detalle instanceof Map<?, ?> map) {
            Map<Object, Object> filtrado = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!"capacities".equals(entry.getKey())) {
                    filtrado.put(entry.getKey(), entry.getValue());
                }
            }
            return ResponseEntity.ok(filtrado);
        }
        return ResponseEntity.ok(detalle);
    }

    @PutMapping("/catalog/manage/services/{id}/capacities/{capacityId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Editar una capacidad de flota: máximo diario, peso, volumen o estado activo (solo ADMIN)")
    public ResponseEntity<Object> updateCapacity(
            @PathVariable long id,
            @PathVariable long capacityId,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(bffService.updateCapacity(id, capacityId, body, tokenOf(jwt)));
    }

    @GetMapping("/report/kpis")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Consultar KPIs de red (retransmite a ms-rutaexpress-report, exclusivo ADMIN)")
    public ResponseEntity<Object> getKpis(
            @RequestParam(defaultValue = "last24h") String range,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Object response = bffService.fetchKpis(range, tokenOf(jwt));
        return ResponseEntity.ok(response);
    }

    @GetMapping("/report/top-services")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Servicios más usados (retransmite a ms-rutaexpress-report, exclusivo ADMIN)")
    public ResponseEntity<Object> getTopServices(
            @RequestParam(defaultValue = "last7d") String range,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(bffService.fetchTopServices(range, tokenOf(jwt)));
    }

    @GetMapping("/audit/timeline/{idEntidad}")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR')")
    @Operation(summary = "Consultar trazabilidad de envío (retransmite a ms-rutaexpress-audit, ADMIN y AUDITOR)")
    public ResponseEntity<Object> getTimeline(
            @PathVariable String idEntidad,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Object response = bffService.fetchTimeline(idEntidad, tokenOf(jwt));
        return ResponseEntity.ok(response);
    }

    @GetMapping("/audit/resolve/{reference}")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR')")
    public ResponseEntity<Object> resolveAuditReference(
            @PathVariable String reference,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(bffService.resolveAuditReference(reference, tokenOf(jwt)));
    }

    @GetMapping("/shipments")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    @Operation(summary = "Listar envíos paginados con filtros (page, size, status, capacity, from, to, q)")
    public ResponseEntity<Object> getShipments(
            @RequestParam Map<String, String> params,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Map<String, String> filtros = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (FILTROS_ENVIOS.contains(entry.getKey()) && entry.getValue() != null && !entry.getValue().isBlank()) {
                filtros.put(entry.getKey(), entry.getValue());
            }
        }
        return ResponseEntity.ok(bffService.fetchShipments(filtros, tokenOf(jwt)));
    }

    @GetMapping("/shipments/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    @Operation(summary = "Conteos por estado y capacidad, y los últimos envíos (un cliente solo ve los suyos)")
    public ResponseEntity<Object> getShipmentsSummary(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(bffService.fetchShipmentsSummary(tokenOf(jwt)));
    }

    @GetMapping("/shipments/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    @Operation(summary = "Obtener un envío por id, con las transiciones permitidas")
    public ResponseEntity<Object> getShipment(
            @PathVariable String id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Object response = bffService.fetchShipment(id, tokenOf(jwt));
        return ResponseEntity.ok(response);
    }

    @GetMapping("/shipments/{id}/timeline")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR')")
    @Operation(summary = "Línea de tiempo unificada del envío: RabbitMQ (shipments) y Kafka (audit)")
    public ResponseEntity<Object> getShipmentTimeline(
            @PathVariable String id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(bffService.fetchShipmentTimeline(id, tokenOf(jwt)));
    }

    @PostMapping("/shipments")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR', 'CLIENTE')")
    @Operation(summary = "Crear envío validando capacidad en catálogo (retransmite a ms-rutaexpress-shipments)")
    public ResponseEntity<Object> createShipment(
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Object response = bffService.createShipment(body, tokenOf(jwt));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/shipments/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR')")
    @Operation(summary = "Cambiar estado del envío: reserva/libera capacidad y dispara eventos (retransmite a ms-rutaexpress-shipments)")
    public ResponseEntity<Object> changeShipmentStatus(
            @PathVariable String id,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Object statusObj = body.get("status");
        String status = statusObj != null ? statusObj.toString() : "";
        Object response = bffService.changeShipmentStatus(id, status, tokenOf(jwt));
        return ResponseEntity.ok(response);
    }

    @PostMapping("/shipments/{id}/capacity/retry")
    @PreAuthorize("hasAnyRole('ADMIN', 'DESPACHADOR')")
    @Operation(summary = "Reintentar la reserva de capacidad de un envío ACEPTADO con capacidad RECHAZADA")
    public ResponseEntity<Object> retryCapacity(
            @PathVariable String id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(bffService.retryShipmentCapacity(id, tokenOf(jwt)));
    }

    @GetMapping("/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Estado UP/DOWN de cada microservicio, sin exponer URLs internas (solo ADMIN)")
    public ResponseEntity<GatewayHealthDto> getStatus() {
        return ResponseEntity.ok(bffService.getStatus());
    }

    private static String tokenOf(Jwt jwt) {
        return jwt != null ? jwt.getTokenValue() : "";
    }
}
