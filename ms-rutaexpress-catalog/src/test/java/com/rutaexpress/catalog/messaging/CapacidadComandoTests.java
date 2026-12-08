package com.rutaexpress.catalog.messaging;

import com.rabbitmq.client.Channel;
import com.rutaexpress.catalog.config.RabbitNombres;
import com.rutaexpress.catalog.model.entity.EstadoReserva;
import com.rutaexpress.catalog.model.entity.FleetCapacity;
import com.rutaexpress.catalog.model.entity.RegistroComandoCapacidad;
import com.rutaexpress.catalog.model.entity.ReservaCapacidad;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import com.rutaexpress.catalog.model.repository.FleetCapacityRepository;
import com.rutaexpress.catalog.model.repository.RegistroComandoCapacidadRepository;
import com.rutaexpress.catalog.model.repository.ReservaCapacidadRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.cache.CacheManager;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CapacidadComandoTests {

    private final JsonMapper mapper = JsonMapper.builder().findAndAddModules().build();
    private final FleetCapacityRepository capacidades = mock(FleetCapacityRepository.class);
    private final RegistroComandoCapacidadRepository registros = mock(RegistroComandoCapacidadRepository.class);
    private final ReservaCapacidadRepository reservas = mock(ReservaCapacidadRepository.class);

    @Test
    @DisplayName("reserva el cupo de la linea preferida y guarda la reserva del envio")
    void reservaElCupoDeLaLineaPreferidaYGuardaLaReservaDelEnvio() {
        FleetCapacity linea = linea(VehicleType.VAN, 0);
        when(registros.findById("cmd-1")).thenReturn(Optional.empty());
        when(capacidades.findLockedAvailable(1L, ZoneType.URBAN_CENTER, 2.0, 0.1))
            .thenReturn(List.of(linea));

        ResultadoCapacidad resultado = procesador().procesar(reserva("cmd-1", "VAN", 3, TipoComando.RESERVAR));

        assertThat(resultado.estado()).isEqualTo(EstadoCapacidad.RESERVADA);
        assertThat(resultado.vehicleType()).isEqualTo("VAN");
        assertThat(linea.getCurrentBookedPackages()).isEqualTo(3);
        assertThat(resultado.capacidadRestante()).isEqualTo(7);

        ArgumentCaptor<RegistroComandoCapacidad> registro = ArgumentCaptor.forClass(RegistroComandoCapacidad.class);
        verify(registros).save(registro.capture());
        assertThat(registro.getValue().getResultado()).isEqualTo("RESERVADA");

        ArgumentCaptor<ReservaCapacidad> reserva = ArgumentCaptor.forClass(ReservaCapacidad.class);
        verify(reservas).saveAndFlush(reserva.capture());
        assertThat(reserva.getValue().getShipmentId()).isEqualTo("RX-cmd-1");
        assertThat(reserva.getValue().getCapacityId()).isEqualTo(1L);
        assertThat(reserva.getValue().getPaquetes()).isEqualTo(3);
        assertThat(reserva.getValue().getEstado()).isEqualTo(EstadoReserva.ACTIVA);
    }

    @Test
    @DisplayName("sin capacidad responde RECHAZADA y no mueve el cupo ni crea reserva")
    void sinCapacidadRespondeRechazadaYNoMueveElCupoNiCreaReserva() {
        FleetCapacity llena = linea(VehicleType.VAN, 10);
        when(registros.findById("cmd-2")).thenReturn(Optional.empty());
        when(capacidades.findLockedAvailable(1L, ZoneType.URBAN_CENTER, 2.0, 0.1))
            .thenReturn(List.of(llena));

        ResultadoCapacidad resultado = procesador().procesar(reserva("cmd-2", "VAN", 1, TipoComando.RESERVAR));

        assertThat(resultado.estado()).isEqualTo(EstadoCapacidad.RECHAZADA);
        assertThat(llena.getCurrentBookedPackages()).isEqualTo(10);
        verify(reservas, never()).saveAndFlush(any(ReservaCapacidad.class));
    }

    @Test
    @DisplayName("si la linea preferida no alcanza usa la primera alternativa con cupo")
    void siLaLineaPreferidaNoAlcanzaUsaLaPrimeraAlternativaConCupo() {
        FleetCapacity llena = linea(VehicleType.VAN, 10);
        FleetCapacity alternativa = linea(VehicleType.TRUCK, 0);
        alternativa.setId(2L);
        when(registros.findById("cmd-alt")).thenReturn(Optional.empty());
        when(capacidades.findLockedAvailable(1L, ZoneType.URBAN_CENTER, 2.0, 0.1))
            .thenReturn(List.of(llena, alternativa));

        ResultadoCapacidad resultado = procesador().procesar(reserva("cmd-alt", "VAN", 2, TipoComando.RESERVAR));

        assertThat(resultado.estado()).isEqualTo(EstadoCapacidad.RESERVADA);
        assertThat(resultado.vehicleType()).isEqualTo("TRUCK");
        assertThat(alternativa.getCurrentBookedPackages()).isEqualTo(2);
        assertThat(llena.getCurrentBookedPackages()).isEqualTo(10);
    }

    @Test
    @DisplayName("un comando ya procesado devuelve el resultado guardado sin tocar la capacidad")
    void unComandoYaProcesadoDevuelveElResultadoGuardadoSinTocarLaCapacidad() {
        when(registros.findById("cmd-3")).thenReturn(
            Optional.of(new RegistroComandoCapacidad("cmd-3", "RESERVAR", "RX-3", "RESERVADA", "VAN", 4, "Capacidad reservada"))
        );

        ResultadoCapacidad resultado = procesador().procesar(reserva("cmd-3", "VAN", 1, TipoComando.RESERVAR));

        assertThat(resultado.estado()).isEqualTo(EstadoCapacidad.RESERVADA);
        assertThat(resultado.capacidadRestante()).isEqualTo(4);
        verifyNoInteractions(capacidades);
        verifyNoInteractions(reservas);
        verify(registros, never()).save(any());
    }

    @Test
    @DisplayName("otro commandId del mismo envio devuelve la reserva existente sin volver a descontar")
    void otroCommandIdDelMismoEnvioDevuelveLaReservaExistenteSinVolverADescontar() {
        FleetCapacity linea = linea(VehicleType.VAN, 3);
        when(registros.findById("cmd-new")).thenReturn(Optional.empty());
        when(reservas.findLockedByShipmentId("shipment-1")).thenReturn(
            Optional.of(new ReservaCapacidad("shipment-1", 1L, 3, "VAN", EstadoReserva.ACTIVA, "cmd-old"))
        );
        when(capacidades.findById(1L)).thenReturn(Optional.of(linea));

        ComandoCapacidad comando = new ComandoCapacidad(
            "cmd-new", TipoComando.RESERVAR, "shipment-1", 1L, "URBAN_CENTER", "VAN", 3, 2.0, 0.1
        );
        ResultadoCapacidad resultado = procesador().procesar(comando);

        assertThat(resultado.estado()).isEqualTo(EstadoCapacidad.RESERVADA);
        assertThat(linea.getCurrentBookedPackages()).isEqualTo(3);

        ArgumentCaptor<RegistroComandoCapacidad> registro = ArgumentCaptor.forClass(RegistroComandoCapacidad.class);
        verify(registros).save(registro.capture());
        assertThat(registro.getValue().getCommandId()).isEqualTo("cmd-new");
        verify(reservas, never()).saveAndFlush(any(ReservaCapacidad.class));
    }

    @Test
    @DisplayName("liberar descuenta en la linea que se reservo y marca la reserva liberada")
    void liberarDescuentaEnLaLineaQueSeReservoYMarcaLaReservaLiberada() {
        FleetCapacity reservada = linea(VehicleType.TRUCK, 5);
        reservada.setId(7L);
        ReservaCapacidad reserva = new ReservaCapacidad("RX-cmd-4", 7L, 2, "TRUCK", EstadoReserva.ACTIVA, "cmd-r");
        when(registros.findById("cmd-4")).thenReturn(Optional.empty());
        when(reservas.findLockedByShipmentId("RX-cmd-4")).thenReturn(Optional.of(reserva));
        when(capacidades.findLockedById(7L)).thenReturn(Optional.of(reservada));

        // El comando dice VAN y 5 paquetes, pero se libera lo realmente reservado: 2 en la línea TRUCK.
        ResultadoCapacidad resultado = procesador().procesar(reserva("cmd-4", "VAN", 5, TipoComando.LIBERAR));

        assertThat(resultado.estado()).isEqualTo(EstadoCapacidad.LIBERADA);
        assertThat(reservada.getCurrentBookedPackages()).isEqualTo(3);
        assertThat(reserva.getEstado()).isEqualTo(EstadoReserva.LIBERADA);
        assertThat(reserva.getLiberacionCommandId()).isEqualTo("cmd-4");
    }

    @Test
    @DisplayName("una segunda liberacion del mismo envio no vuelve a descontar")
    void unaSegundaLiberacionDelMismoEnvioNoVuelveADescontar() {
        FleetCapacity linea = linea(VehicleType.VAN, 4);
        ReservaCapacidad liberada = new ReservaCapacidad(
            "RX-cmd-5", 1L, 2, "VAN", EstadoReserva.LIBERADA, "cmd-r", "cmd-previo"
        );
        when(registros.findById("cmd-5")).thenReturn(Optional.empty());
        when(reservas.findLockedByShipmentId("RX-cmd-5")).thenReturn(Optional.of(liberada));

        ResultadoCapacidad resultado = procesador().procesar(reserva("cmd-5", "VAN", 2, TipoComando.LIBERAR));

        assertThat(resultado.estado()).isEqualTo(EstadoCapacidad.LIBERADA);
        assertThat(linea.getCurrentBookedPackages()).isEqualTo(4);
        verify(capacidades, never()).findLockedById(anyLong());
    }

    @Test
    @DisplayName("liberar un envio sin reserva no cambia ningun contador")
    void liberarUnEnvioSinReservaNoCambiaNingunContador() {
        when(registros.findById("cmd-6")).thenReturn(Optional.empty());

        ResultadoCapacidad resultado = procesador().procesar(reserva("cmd-6", "VAN", 5, TipoComando.LIBERAR));

        assertThat(resultado.estado()).isEqualTo(EstadoCapacidad.LIBERADA);
        verifyNoInteractions(capacidades);
    }

    @Test
    @DisplayName("liberar nunca deja el cupo en negativo")
    void liberarNuncaDejaElCupoEnNegativo() {
        FleetCapacity linea = linea(VehicleType.VAN, 1);
        when(registros.findById("cmd-4b")).thenReturn(Optional.empty());
        when(reservas.findLockedByShipmentId("RX-cmd-4b"))
            .thenReturn(Optional.of(new ReservaCapacidad("RX-cmd-4b", 1L, 5, "VAN", EstadoReserva.ACTIVA, "cmd-r")));
        when(capacidades.findLockedById(1L)).thenReturn(Optional.of(linea));

        procesador().procesar(reserva("cmd-4b", "VAN", 5, TipoComando.LIBERAR));

        assertThat(linea.getCurrentBookedPackages()).isZero();
    }

    @Test
    @DisplayName("reserva sin vehiculo preferido reutiliza una reserva previamente liberada")
    void reservaSinVehiculoPreferidoReutilizaReservaLiberada() {
        FleetCapacity linea = linea(VehicleType.VAN, 0);
        ReservaCapacidad liberada = new ReservaCapacidad(
            "RX-cmd-reuse", 1L, 2, "VAN", EstadoReserva.LIBERADA, "cmd-r0", "cmd-l0"
        );
        when(registros.findById("cmd-reuse")).thenReturn(Optional.empty());
        when(reservas.findLockedByShipmentId("RX-cmd-reuse")).thenReturn(Optional.of(liberada));
        when(capacidades.findLockedAvailable(1L, ZoneType.URBAN_CENTER, 2.0, 0.1))
            .thenReturn(List.of(linea));

        ResultadoCapacidad resultado = procesador().procesar(reserva("cmd-reuse", null, 2, TipoComando.RESERVAR));

        assertThat(resultado.estado()).isEqualTo(EstadoCapacidad.RESERVADA);
        assertThat(resultado.vehicleType()).isEqualTo("VAN");
        assertThat(liberada.getEstado()).isEqualTo(EstadoReserva.ACTIVA);
        assertThat(liberada.getReservaCommandId()).isEqualTo("cmd-reuse");
        assertThat(linea.getCurrentBookedPackages()).isEqualTo(2);
    }

    @Test
    @DisplayName("un comando con zona desconocida es un error no recuperable para el consumidor")
    void unComandoConZonaDesconocidaEsUnErrorNoRecuperable() throws Exception {
        when(registros.findById("cmd-5")).thenReturn(Optional.empty());

        CapacidadComandoListener consumidor = listener(procesador(), publicadorQue(true), 3);
        Channel canal = mock(Channel.class);
        consumidor.onComando(mensaje(7, "capacity.reserve", reservaJson("cmd-5", "MARTE", null)), canal);

        verify(canal).basicNack(7, false, false);
        verify(canal, never()).basicAck(anyLong(), anyBoolean());
    }

    @Test
    @DisplayName("procesa y publica el resultado antes de confirmar con ACK")
    void procesaYPublicaElResultadoAntesDeConfirmarConAck() throws Exception {
        CapacidadEventoPublicador publicador = publicadorQue(true);
        when(registros.findById("cmd-6")).thenReturn(Optional.empty());
        when(capacidades.findLockedAvailable(1L, ZoneType.URBAN_CENTER, 2.0, 0.1))
            .thenReturn(List.of(linea(VehicleType.VAN, 0)));
        Channel canal = mock(Channel.class);

        listener(procesador(), publicador, 3)
            .onComando(mensaje(8, "capacity.reserve", reservaJson("cmd-6", "URBAN_CENTER", "VAN")), canal);

        verify(publicador).publicar(any());
        verify(canal).basicAck(8, false);
        verify(canal, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
    }

    @Test
    @DisplayName("si el broker nunca confirma el resultado el comando va a la DLQ tras los reintentos")
    void siElBrokerNuncaConfirmaElResultadoVaALaDlqTrasReintentos() throws Exception {
        CapacidadEventoPublicador publicador = publicadorQue(false);
        when(registros.findById("cmd-7")).thenReturn(Optional.empty());
        when(capacidades.findLockedAvailable(1L, ZoneType.URBAN_CENTER, 2.0, 0.1))
            .thenReturn(List.of(linea(VehicleType.VAN, 0)));
        Channel canal = mock(Channel.class);

        listener(procesador(), publicador, 3)
            .onComando(mensaje(9, "capacity.reserve", reservaJson("cmd-7", "URBAN_CENTER", "VAN")), canal);

        verify(publicador, times(3)).publicar(any());
        verify(canal).basicNack(9, false, false);
    }

    private CapacidadComandoProcesador procesador() {
        return new CapacidadComandoProcesador(capacidades, registros, reservas, mock(CacheManager.class));
    }

    private CapacidadEventoPublicador publicadorQue(boolean ok) {
        CapacidadEventoPublicador publicador = mock(CapacidadEventoPublicador.class);
        if (!ok) {
            doThrow(new MensajeriaNoDisponibleException("broker caído")).when(publicador).publicar(any());
        }
        return publicador;
    }

    private CapacidadComandoListener listener(
        CapacidadComandoProcesador procesador,
        CapacidadEventoPublicador publicador,
        int intentos
    ) {
        RabbitNombres nombres = new RabbitNombres();
        nombres.getConsumer().setMaxAttempts(intentos);
        nombres.getConsumer().setInitialIntervalMs(0);
        return new CapacidadComandoListener(procesador, publicador, nombres, mapper);
    }

    private FleetCapacity linea(VehicleType tipo, int usados) {
        FleetCapacity capacity = new FleetCapacity(
            null,
            ZoneType.URBAN_CENTER,
            tipo,
            10,
            usados,
            100.0,
            10.0,
            true
        );
        capacity.setId(1L);
        return capacity;
    }

    private ComandoCapacidad reserva(
        String commandId,
        String vehicleType,
        int paquetes,
        TipoComando tipo
    ) {
        return new ComandoCapacidad(
            commandId,
            tipo,
            "RX-" + commandId,
            1L,
            "URBAN_CENTER",
            vehicleType,
            paquetes,
            2.0,
            0.1
        );
    }

    private String reservaJson(String commandId, String zona, String vehiculo) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("shipmentId", "RX-" + commandId);
        payload.put("serviceId", 1);
        payload.put("zone", zona);
        payload.put("vehicleType", vehiculo);
        payload.put("packagesCount", 3);
        payload.put("weightKg", 2.0);
        payload.put("volumeM3", 0.1);

        Map<String, Object> sobre = new LinkedHashMap<>();
        sobre.put("type", "capacity.reserve.requested");
        sobre.put("eventId", commandId);
        sobre.put("timestamp", "2026-09-10T12:00:00Z");
        sobre.put("traceId", "trace");
        sobre.put("correlationId", "RX-" + commandId);
        sobre.put("payload", payload);
        return mapper.writeValueAsString(sobre);
    }

    private Message mensaje(long etiqueta, String clave, String cuerpo) {
        MessageProperties props = new MessageProperties();
        props.setDeliveryTag(etiqueta);
        props.setReceivedRoutingKey(clave);
        props.setMessageId("msg-" + etiqueta);
        return new Message(cuerpo.getBytes(StandardCharsets.UTF_8), props);
    }
}
