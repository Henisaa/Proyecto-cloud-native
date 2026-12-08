package com.rutaexpress.shipments.mensajeria;

import com.rutaexpress.shipments.dominio.Envio;
import com.rutaexpress.shipments.dominio.EnvioRepositorio;
import com.rutaexpress.shipments.dominio.EstadoCapacidad;
import com.rutaexpress.shipments.dominio.EstadoEnvio;
import com.rutaexpress.shipments.dominio.RegistroAuditoriaEnvio;
import com.rutaexpress.shipments.dominio.RegistroAuditoriaRepositorio;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Idempotencia y orden de los resultados de capacidad (P1-02). */
class AuditoriaEnvioServiceTests {

    private final JsonMapper mapper = JsonMapper.builder().findAndAddModules().build();
    private final EnvioRepositorio envios = mock(EnvioRepositorio.class);
    private final RegistroAuditoriaRepositorio registros = mock(RegistroAuditoriaRepositorio.class);
    private final AuditoriaEnvioService servicio = new AuditoriaEnvioService(envios, registros);

    @Test
    void unaReservaConfirmadaDeUnEnvioPendienteLoDejaReservado() {
        Envio envio = envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.PENDIENTE, "cmd-1");
        ResultadoAplicado resultado = aplicar(envio, "cmd-1", "RESERVADA");

        assertThat(envio.getCapacityStatus()).isEqualTo(EstadoCapacidad.RESERVADA);
        assertThat(envio.isCapacityReserved()).isTrue();
        assertThat(resultado.accion()).isEqualTo(AccionPosterior.NINGUNA);
        verify(registros).save(any(RegistroAuditoriaEnvio.class));
    }

    @Test
    void unResultadoDuplicadoNoCambiaNada() {
        Envio envio = envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.LIBERADA, "cmd-1");
        when(registros.existsById("cmd-1:resultado")).thenReturn(true);

        ResultadoAplicado resultado = servicio.aplicarResultadoCapacidad(
                sobre("cmd-1:resultado", "RESERVADA", "s-1"),
                "catalog.capacity.reserved"
        );

        assertThat(resultado.accion()).isEqualTo(AccionPosterior.NINGUNA);
        assertThat(envio.getCapacityStatus()).isEqualTo(EstadoCapacidad.LIBERADA);
        verify(envios, never()).save(any(Envio.class));
        verify(registros, never()).save(any(RegistroAuditoriaEnvio.class));
    }

    @Test
    void unaReservaAtrasadaNoDevuelveAReservadaUnEnvioYaLiberado() {
        Envio envio = envio(EstadoEnvio.CANCELADO, EstadoCapacidad.LIBERADA, "cmd-1");

        ResultadoAplicado resultado = aplicar(envio, "cmd-1", "RESERVADA");

        assertThat(envio.getCapacityStatus()).isEqualTo(EstadoCapacidad.LIBERADA);
        assertThat(resultado.accion()).isEqualTo(AccionPosterior.NINGUNA);
        ArgumentCaptor<RegistroAuditoriaEnvio> registro = ArgumentCaptor.forClass(RegistroAuditoriaEnvio.class);
        verify(registros).save(registro.capture());
        assertThat(registro.getValue().getDetalle()).contains("ignorado");
    }

    @Test
    void unResultadoDeUnComandoAnteriorSeDescarta() {
        Envio envio = envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.PENDIENTE, "cmd-nuevo");

        aplicar(envio, "cmd-viejo", "RECHAZADA");

        assertThat(envio.getCapacityStatus()).isEqualTo(EstadoCapacidad.PENDIENTE);
    }

    @Test
    void unaReservaQueLlegaDespuesDeCancelarPideUnaUnicaCompensacion() {
        Envio envio = envio(EstadoEnvio.CANCELADO, EstadoCapacidad.PENDIENTE, "cmd-1");

        ResultadoAplicado resultado = aplicar(envio, "cmd-1", "RESERVADA");

        assertThat(envio.getCapacityStatus()).isEqualTo(EstadoCapacidad.LIBERACION_PENDIENTE);
        assertThat(resultado.accion()).isEqualTo(AccionPosterior.COMPENSAR);
        assertThat(resultado.envio()).isSameAs(envio);

        // La reentrega del mismo evento ya no vuelve a compensar.
        when(registros.existsById("cmd-1:resultado")).thenReturn(true);
        ResultadoAplicado repetido = servicio.aplicarResultadoCapacidad(
                sobre("cmd-1:resultado", "RESERVADA", "s-1"),
                "catalog.capacity.reserved"
        );
        assertThat(repetido.accion()).isEqualTo(AccionPosterior.NINGUNA);
    }

    @Test
    void unaReservaRechazadaAvisaAlCliente() {
        Envio envio = envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.PENDIENTE, "cmd-1");

        ResultadoAplicado resultado = aplicar(envio, "cmd-1", "RECHAZADA");

        assertThat(envio.getCapacityStatus()).isEqualTo(EstadoCapacidad.RECHAZADA);
        assertThat(resultado.accion()).isEqualTo(AccionPosterior.NOTIFICAR_RECHAZO);
    }

    @Test
    void laLiberacionConfirmadaCierraTantoLaReservadaComoLaPendienteDeLiberar() {
        Envio reservada = envio(EstadoEnvio.CANCELADO, EstadoCapacidad.RESERVADA, "cmd-1");
        aplicar(reservada, "cmd-liberar", "LIBERADA");
        assertThat(reservada.getCapacityStatus()).isEqualTo(EstadoCapacidad.LIBERADA);

        Envio pendiente = envio(EstadoEnvio.CANCELADO, EstadoCapacidad.LIBERACION_PENDIENTE, "cmd-1");
        aplicar(pendiente, "cmd-comp", "LIBERADA");
        assertThat(pendiente.getCapacityStatus()).isEqualTo(EstadoCapacidad.LIBERADA);
    }

    @Test
    void unaLiberacionDeUnEnvioPendienteSeIgnora() {
        Envio envio = envio(EstadoEnvio.CANCELADO, EstadoCapacidad.PENDIENTE, "cmd-1");

        aplicar(envio, "cmd-liberar", "LIBERADA");

        assertThat(envio.getCapacityStatus()).isEqualTo(EstadoCapacidad.PENDIENTE);
    }

    private ResultadoAplicado aplicar(Envio envio, String comando, String resultado) {
        when(envios.findById(envio.getId())).thenReturn(Optional.of(envio));
        return servicio.aplicarResultadoCapacidad(
                sobre(comando + ":resultado", resultado, envio.getId()),
                "catalog.capacity." + resultado.toLowerCase()
        );
    }

    private JsonNode sobre(String eventId, String resultado, String envioId) {
        return mapper.readTree(
                "{\"eventId\":\"" + eventId + "\",\"type\":\"catalog.capacity.x\",\"timestamp\":\"2026-10-20T10:00:00Z\","
                        + "\"payload\":{\"shipmentId\":\"" + envioId + "\",\"result\":\"" + resultado + "\",\"vehicleType\":\"VAN\"}}"
        );
    }

    private Envio envio(EstadoEnvio estado, EstadoCapacidad capacidad, String comando) {
        Envio envio = new Envio();
        envio.setId("s-1");
        envio.setTrackingCode("RX-TEST1234");
        envio.setStatus(estado);
        envio.setCapacityStatus(capacidad);
        envio.setLastReserveCommandId(comando);
        envio.setRecipientName("Ana");
        return envio;
    }
}
