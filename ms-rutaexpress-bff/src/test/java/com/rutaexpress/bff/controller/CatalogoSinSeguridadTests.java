package com.rutaexpress.bff.controller;

import com.rutaexpress.bff.service.BffGatewayService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Modo sin seguridad (SECURITY_ENABLED=false): no hay Authentication y el detalle del catálogo no debe fallar. */
class CatalogoSinSeguridadTests {

    private final BffGatewayService servicio = mock(BffGatewayService.class);
    private final BffController controlador = new BffController(servicio);

    @Test
    void sinAutenticacionElDetalleDelCatalogoRespondeYMuestraLasCapacidades() {
        Map<String, Object> detalle = Map.of("id", 1, "capacities", List.of(Map.of("zone", "URBAN_CENTER")));
        when(servicio.fetchCatalogService(1L, "")).thenReturn(detalle);

        ResponseEntity<Object> respuesta = controlador.getCatalogService(1L, null, null);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(respuesta.getBody()).isEqualTo(detalle);
    }
}
