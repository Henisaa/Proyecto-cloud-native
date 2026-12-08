package com.rutaexpress.shipments;

import com.rutaexpress.shipments.dominio.EstadoCapacidad;
import com.rutaexpress.shipments.dominio.EstadoEnvio;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EstadoEnvioTests {

    @Test
    void creadoSoloPuedePasarAAceptadoOCancelado() {
        assertTrue(EstadoEnvio.CREADO.puedeTransicionarA(EstadoEnvio.ACEPTADO));
        assertTrue(EstadoEnvio.CREADO.puedeTransicionarA(EstadoEnvio.CANCELADO));
        assertFalse(EstadoEnvio.CREADO.puedeTransicionarA(EstadoEnvio.EN_BODEGA));
        assertFalse(EstadoEnvio.CREADO.puedeTransicionarA(EstadoEnvio.EN_RUTA));
    }

    @Test
    void noSePuedePasarAEnRutaSinAceptar() {
        assertFalse(EstadoEnvio.CREADO.puedeTransicionarA(EstadoEnvio.EN_RUTA));
        assertTrue(EstadoEnvio.EN_BODEGA.puedeTransicionarA(EstadoEnvio.EN_RUTA));
    }

    @Test
    void flujoCompletoHastaEntregado() {
        assertTrue(EstadoEnvio.CREADO.puedeTransicionarA(EstadoEnvio.ACEPTADO));
        assertTrue(EstadoEnvio.ACEPTADO.puedeTransicionarA(EstadoEnvio.EN_BODEGA));
        assertTrue(EstadoEnvio.EN_BODEGA.puedeTransicionarA(EstadoEnvio.EN_RUTA));
        assertTrue(EstadoEnvio.EN_RUTA.puedeTransicionarA(EstadoEnvio.ENTREGADO));
        assertTrue(EstadoEnvio.ENTREGADO.isEsFinal());
    }

    @Test
    void entregadoYCanceladoSonFinales() {
        assertFalse(EstadoEnvio.ENTREGADO.puedeTransicionarA(EstadoEnvio.CANCELADO));
        assertFalse(EstadoEnvio.CANCELADO.puedeTransicionarA(EstadoEnvio.ACEPTADO));
    }

    @Test
    void desdeAceptaMinusculasYRechazaValoresInvalidos() {
        assertEquals(EstadoEnvio.ACEPTADO, EstadoEnvio.desde("aceptado"));
        assertThrows(IllegalArgumentException.class, () -> EstadoEnvio.desde("VOLANDO"));
    }

    @Test
    void aceptadoSoloOfreceEnBodegaConLaCapacidadReservadaOSinIntegracion() {
        List<EstadoEnvio> conCupo = EstadoEnvio.ACEPTADO.transicionesPermitidas(EstadoCapacidad.RESERVADA);
        assertEquals(List.of(EstadoEnvio.EN_BODEGA, EstadoEnvio.CANCELADO), conCupo);
        assertTrue(EstadoEnvio.ACEPTADO.transicionesPermitidas(EstadoCapacidad.NO_APLICA).contains(EstadoEnvio.EN_BODEGA));

        for (EstadoCapacidad capacidad : List.of(
                EstadoCapacidad.PENDIENTE,
                EstadoCapacidad.RECHAZADA,
                EstadoCapacidad.LIBERACION_PENDIENTE,
                EstadoCapacidad.LIBERADA
        )) {
            assertEquals(
                    List.of(EstadoEnvio.CANCELADO),
                    EstadoEnvio.ACEPTADO.transicionesPermitidas(capacidad),
                    "con capacidad " + capacidad + " solo se puede cancelar"
            );
        }
    }

    @Test
    void laCapacidadNoAfectaALasTransicionesDeOtrosEstados() {
        assertEquals(
                EstadoEnvio.EN_BODEGA.transicionesPermitidas(),
                EstadoEnvio.EN_BODEGA.transicionesPermitidas(EstadoCapacidad.RECHAZADA)
        );
    }
}
