package com.rutaexpress.bff.service;

import com.rutaexpress.bff.model.dto.DashboardSummaryDto;
import com.rutaexpress.bff.model.dto.GatewayHealthDto;
import com.rutaexpress.bff.model.dto.UserProfileDto;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Map;

public interface BffGatewayService {

    UserProfileDto getUserProfile(Jwt jwt);

    DashboardSummaryDto buildDashboard(Jwt jwt);

    Object fetchCatalogServices(String token);

    Object fetchCatalogService(long id, String token);

    Object updateCapacity(long serviceId, long capacityId, Map<String, Object> body, String token);

    Object fetchKpis(String range, String token);

    Object fetchTopServices(String range, String token);

    Object fetchTimeline(String idEntidad, String token);

    Object fetchShipments(Map<String, String> filtros, String token);

    Object fetchShipmentsSummary(String token);

    Object fetchShipment(String id, String token);

    Object resolveAuditReference(String reference, String token);

    Object fetchShipmentTimeline(String id, String token);

    Object createShipment(Map<String, Object> body, String token);

    Object changeShipmentStatus(String id, String status, String token);

    Object retryShipmentCapacity(String id, String token);

    GatewayHealthDto getStatus();
}
