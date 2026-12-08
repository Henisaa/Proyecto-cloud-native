package com.rutaexpress.shipments;

import com.rutaexpress.shipments.cliente.CatalogoCliente;
import com.rutaexpress.shipments.dominio.Envio;
import com.rutaexpress.shipments.dominio.EnvioRepositorio;
import com.rutaexpress.shipments.dominio.EstadoCapacidad;
import com.rutaexpress.shipments.dominio.EstadoEnvio;
import com.rutaexpress.shipments.dominio.RegistroAuditoriaRepositorio;
import com.rutaexpress.shipments.eventos.EnvioEventPublisher;
import com.rutaexpress.shipments.mensajeria.IdsComando;
import com.rutaexpress.shipments.mensajeria.MensajeriaNoDisponibleException;
import com.rutaexpress.shipments.mensajeria.MensajeriaPublicador;
import com.rutaexpress.shipments.servicio.EnvioNoEncontradoException;
import com.rutaexpress.shipments.servicio.EnvioServicio;
import com.rutaexpress.shipments.servicio.TransicionInvalidaException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EnvioServicioTests {

    private final EnvioRepositorio repositorio = mock(EnvioRepositorio.class);
    private final RegistroAuditoriaRepositorio registros = mock(RegistroAuditoriaRepositorio.class);
    private final EnvioEventPublisher eventos = mock(EnvioEventPublisher.class);
    private final MensajeriaPublicador mensajeria = mock(MensajeriaPublicador.class);
    private final EnvioServicio servicio = new EnvioServicio(
            repositorio,
            registros,
            new CatalogoCliente(mock(RestClient.class), true),
            eventos,
            mensajeria,
            new TransactionTemplate(mock(PlatformTransactionManager.class))
    );

    @AfterEach
    void limpiarContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void publicaElComandoDeReservaDespuesDeEstadosYNotificaciones() {
        Envio envio = envio(EstadoEnvio.CREADO, EstadoCapacidad.NO_APLICA);
        prepararGuardado(envio);

        servicio.cambiarEstado("shipment-1", "ACEPTADO", "token");

        InOrder orden = inOrder(mensajeria, eventos);
        orden.verify(mensajeria).publicarEstado(any(), any());
        orden.verify(eventos).publicarCambioEstado(any(), any());
        orden.verify(mensajeria).enviarEmailEstado(any(), anyString(), anyString());
        orden.verify(mensajeria).solicitarReserva(any(), any());
        assertThat(envio.getCapacityStatus()).isEqualTo(EstadoCapacidad.PENDIENTE);
        assertThat(envio.getLastReserveCommandId()).isNotBlank();
    }

    @Test
    void elComandoDeReservaUsaElCommandIdGuardadoEnElEnvio() {
        Envio envio = envio(EstadoEnvio.CREADO, EstadoCapacidad.NO_APLICA);
        prepararGuardado(envio);

        servicio.cambiarEstado("shipment-1", "ACEPTADO", "token");

        verify(mensajeria).solicitarReserva(any(), eq(envio.getLastReserveCommandId()));
    }

    @Test
    void conLaCapacidadRechazadaNoSePuedePasarAEnBodega() {
        Envio envio = envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.RECHAZADA);
        prepararGuardado(envio);

        assertThatThrownBy(() -> servicio.cambiarEstado("shipment-1", "EN_BODEGA", "token"))
                .isInstanceOf(TransicionInvalidaException.class)
                .hasMessageContaining("rechazada");

        assertThat(envio.getStatus()).isEqualTo(EstadoEnvio.ACEPTADO);
        verifyNoInteractions(mensajeria);
    }

    @Test
    void conLaCapacidadPendienteNoSePuedePasarAEnBodega() {
        prepararGuardado(envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.PENDIENTE));

        assertThatThrownBy(() -> servicio.cambiarEstado("shipment-1", "EN_BODEGA", "token"))
                .isInstanceOf(TransicionInvalidaException.class)
                .hasMessageContaining("pendiente");
    }

    @Test
    void conLaCapacidadReservadaSiSePuedePasarAEnBodega() {
        Envio envio = envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.RESERVADA);
        prepararGuardado(envio);

        servicio.cambiarEstado("shipment-1", "EN_BODEGA", "token");

        assertThat(envio.getStatus()).isEqualTo(EstadoEnvio.EN_BODEGA);
        verify(mensajeria).generarTicketBodega(any());
    }

    @Test
    void cancelarConCupoReservadoPublicaLaLiberacionAlFinalConUnIdDeterminista() {
        Envio envio = envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.RESERVADA);
        prepararGuardado(envio);

        servicio.cambiarEstado("shipment-1", "CANCELADO", "token");

        InOrder orden = inOrder(mensajeria, eventos);
        orden.verify(mensajeria).publicarEstado(any(), any());
        orden.verify(eventos).publicarCambioEstado(any(), any());
        orden.verify(mensajeria).solicitarLiberacion(any(), eq(IdsComando.liberacionPorCancelacion("shipment-1")));
    }

    @Test
    void siFallaLaPublicacionDelEstadoNoSePublicaNingunaLiberacion() {
        Envio envio = envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.RESERVADA);
        prepararGuardado(envio);
        doThrow(new MensajeriaNoDisponibleException("broker caído")).when(mensajeria).publicarEstado(any(), any());

        assertThatThrownBy(() -> servicio.cambiarEstado("shipment-1", "CANCELADO", "token"))
                .isInstanceOf(MensajeriaNoDisponibleException.class);

        verify(mensajeria, never()).solicitarLiberacion(any(), any());
    }

    @Test
    void cancelarSinCupoReservadoNoPideLiberacion() {
        prepararGuardado(envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.PENDIENTE));

        servicio.cambiarEstado("shipment-1", "CANCELADO", "token");

        verify(mensajeria, never()).solicitarLiberacion(any(), any());
    }

    @Test
    void reintentarLaReservaDeUnEnvioRechazadoVuelveAPendienteYPublicaUnComandoNuevo() {
        Envio envio = envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.RECHAZADA);
        envio.setLastReserveCommandId("viejo");
        prepararGuardado(envio);

        servicio.reintentarReserva("shipment-1");

        assertThat(envio.getCapacityStatus()).isEqualTo(EstadoCapacidad.PENDIENTE);
        assertThat(envio.getLastReserveCommandId()).isNotEqualTo("viejo");
        verify(mensajeria).solicitarReserva(any(), eq(envio.getLastReserveCommandId()));
    }

    @Test
    void soloSeReintentaLaReservaCuandoEstaRechazada() {
        prepararGuardado(envio(EstadoEnvio.ACEPTADO, EstadoCapacidad.RESERVADA));

        assertThatThrownBy(() -> servicio.reintentarReserva("shipment-1"))
                .isInstanceOf(TransicionInvalidaException.class);
        verifyNoInteractions(mensajeria);
    }

    @Test
    void unClienteNoPuedeVerElEnvioDeOtroCliente() {
        autenticarCliente("oid-cliente-a");
        Envio envio = envio(EstadoEnvio.CREADO, EstadoCapacidad.NO_APLICA);
        envio.setOwnerOid("oid-cliente-b");
        prepararGuardado(envio);

        assertThatThrownBy(() -> servicio.obtener("shipment-1"))
                .isInstanceOf(EnvioNoEncontradoException.class);
    }

    @Test
    void unClienteVeSuPropioEnvio() {
        autenticarCliente("oid-cliente-a");
        Envio envio = envio(EstadoEnvio.CREADO, EstadoCapacidad.NO_APLICA);
        envio.setOwnerOid("oid-cliente-a");
        prepararGuardado(envio);

        assertThat(servicio.obtener("shipment-1").id()).isEqualTo("shipment-1");
    }

    @Test
    void unClienteTampocoVeLosEnviosAntiguosSinDueno() {
        autenticarCliente("oid-cliente-a");
        prepararGuardado(envio(EstadoEnvio.CREADO, EstadoCapacidad.NO_APLICA));

        assertThatThrownBy(() -> servicio.obtener("shipment-1"))
                .isInstanceOf(EnvioNoEncontradoException.class);
    }

    @Test
    void unDespachadorVeCualquierEnvio() {
        autenticar("oid-despachador", "DESPACHADOR");
        Envio envio = envio(EstadoEnvio.CREADO, EstadoCapacidad.NO_APLICA);
        envio.setOwnerOid("oid-cliente-b");
        prepararGuardado(envio);

        assertThat(servicio.obtener("shipment-1").id()).isEqualTo("shipment-1");
    }

    @Test
    void clienteConAuditorSigueLimitadoASusEnviosFueraDelTimeline() {
        Jwt jwt = Jwt.withTokenValue("mixed").header("alg", "none")
                .claim("oid", "oid-cliente-a").subject("mixed").build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(
                        new SimpleGrantedAuthority("ROLE_CLIENTE"),
                        new SimpleGrantedAuthority("ROLE_AUDITOR")
                ))
        );
        Envio envio = envio(EstadoEnvio.CREADO, EstadoCapacidad.NO_APLICA);
        envio.setOwnerOid("oid-cliente-b");
        prepararGuardado(envio);

        assertThatThrownBy(() -> servicio.obtener("shipment-1"))
                .isInstanceOf(EnvioNoEncontradoException.class);
    }

    @Test
    void referenciaDeAuditoriaPorIdSoloDevuelveIdentificadores() {
        when(repositorio.findById("shipment-1")).thenReturn(Optional.of(envio(EstadoEnvio.CREADO, EstadoCapacidad.NO_APLICA)));
        assertThat(servicio.referenciaAuditoria("shipment-1"))
                .containsExactlyInAnyOrderEntriesOf(Map.of("id", "shipment-1", "trackingCode", "RX-TEST1234"));
        verify(repositorio, never()).findByTrackingCodeIgnoreCase(any());
    }

    @Test
    void referenciaDeAuditoriaResuelveCodigoSinListarEnvios() {
        when(repositorio.findById("rx-test1234")).thenReturn(Optional.empty());
        when(repositorio.findByTrackingCodeIgnoreCase("rx-test1234"))
                .thenReturn(Optional.of(envio(EstadoEnvio.CREADO, EstadoCapacidad.NO_APLICA)));
        assertThat(servicio.referenciaAuditoria("rx-test1234").get("id")).isEqualTo("shipment-1");
    }

    @Test
    void referenciaDeAuditoriaInexistenteDevuelveNoEncontrado() {
        when(repositorio.findById("unknown")).thenReturn(Optional.empty());
        when(repositorio.findByTrackingCodeIgnoreCase("unknown")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.referenciaAuditoria("unknown"))
                .isInstanceOf(EnvioNoEncontradoException.class);
    }

    private void prepararGuardado(Envio envio) {
        when(repositorio.findById("shipment-1")).thenReturn(Optional.of(envio));
        when(repositorio.saveAndFlush(any(Envio.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Envio envio(EstadoEnvio estado, EstadoCapacidad capacidad) {
        Envio envio = new Envio();
        envio.setId("shipment-1");
        envio.setTrackingCode("RX-TEST1234");
        envio.setStatus(estado);
        envio.setCapacityStatus(capacidad);
        envio.setRecipientName("Ana");
        envio.setRecipientEmail("ana@example.com");
        return envio;
    }

    private void autenticarCliente(String oid) {
        autenticar(oid, "CLIENTE");
    }

    private void autenticar(String oid, String rol) {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("oid", oid)
                .claim("preferred_username", oid + "@rutaexpress.local")
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + rol)), oid + "@rutaexpress.local")
        );
    }
}
