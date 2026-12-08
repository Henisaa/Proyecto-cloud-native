package com.rutaexpress.catalog.messaging;

import com.rutaexpress.catalog.model.entity.EstadoReserva;
import com.rutaexpress.catalog.model.entity.FleetCapacity;
import com.rutaexpress.catalog.model.entity.RegistroComandoCapacidad;
import com.rutaexpress.catalog.model.entity.ReservaCapacidad;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import com.rutaexpress.catalog.model.repository.FleetCapacityRepository;
import com.rutaexpress.catalog.model.repository.RegistroComandoCapacidadRepository;
import com.rutaexpress.catalog.model.repository.ReservaCapacidadRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Aplica los comandos de capacidad sobre la base de datos de catalog.
 *  - Idempotente por comando: un commandId ya registrado devuelve su resultado sin volver a mover la capacidad.
 *  - Idempotente por envío: la reserva se guarda en tb_capacity_reservations con shipment_id único. Reservar dos
 *    veces el mismo envío devuelve la reserva existente; liberar dos veces descuenta una sola vez.
 *  - Consistente: las líneas de flota y la reserva se leen con bloqueo pesimista (SELECT ... FOR UPDATE).
 *  - La liberación actúa siempre sobre la línea que se reservó, no sobre la que indique el comando.
 *  - Una capacidad insuficiente no es un error técnico: se registra como RECHAZADA y se comunica con un evento.
 */
@Service
public class CapacidadComandoProcesador {

    private static final Logger log = LoggerFactory.getLogger(CapacidadComandoProcesador.class);

    private final FleetCapacityRepository capacidades;
    private final RegistroComandoCapacidadRepository registros;
    private final ReservaCapacidadRepository reservas;
    private final CacheManager cacheManager;

    public CapacidadComandoProcesador(
        FleetCapacityRepository capacidades,
        RegistroComandoCapacidadRepository registros,
        ReservaCapacidadRepository reservas,
        CacheManager cacheManager
    ) {
        this.capacidades = capacidades;
        this.registros = registros;
        this.reservas = reservas;
        this.cacheManager = cacheManager;
    }

    @Transactional
    public ResultadoCapacidad procesar(ComandoCapacidad comando) {
        RegistroComandoCapacidad previo = registros.findById(comando.commandId()).orElse(null);
        if (previo != null) {
            log.info("Comando {} ya procesado: se devuelve el resultado registrado", comando.commandId());
            return aResultado(previo, comando.serviceId());
        }

        ResultadoCapacidad resultado = switch (comando.tipo()) {
            case RESERVAR -> reservar(comando);
            case LIBERAR -> liberar(comando);
        };

        String detalle = resultado.detalle();
        String detalleCorto = detalle.substring(0, Math.min(detalle.length(), 250));

        registros.save(new RegistroComandoCapacidad(
            comando.commandId(),
            comando.tipo().name(),
            comando.shipmentId(),
            resultado.estado().name(),
            resultado.vehicleType(),
            resultado.capacidadRestante(),
            detalleCorto,
            Instant.now()
        ));
        invalidarCacheTrasCommit(comando.serviceId());
        log.info("Comando {} ({}) del envío {}: {}", comando.commandId(), comando.tipo(), comando.shipmentId(), resultado.estado());
        return resultado;
    }

    private ResultadoCapacidad reservar(ComandoCapacidad comando) {
        ReservaCapacidad existente = reservas.findLockedByShipmentId(comando.shipmentId()).orElse(null);
        if (existente != null && existente.getEstado() == EstadoReserva.ACTIVA) {
            int restante = capacidades.findById(existente.getCapacityId())
                .map(FleetCapacity::getAvailablePackages)
                .orElse(0);
            return new ResultadoCapacidad(
                comando.commandId(),
                comando.shipmentId(),
                comando.serviceId(),
                EstadoCapacidad.RESERVADA,
                existente.getVehicleType(),
                restante,
                "Capacidad ya reservada para este envío"
            );
        }

        ZoneType zona = ZoneType.valueOf(comando.zona());
        FleetCapacity linea = seleccionarLinea(comando, zona);
        if (linea == null) {
            return new ResultadoCapacidad(
                comando.commandId(),
                comando.shipmentId(),
                comando.serviceId(),
                EstadoCapacidad.RECHAZADA,
                null,
                0,
                "Sin capacidad disponible en " + zona.name() + " para " + comando.packagesCount() + " paquete(s)"
            );
        }

        linea.setCurrentBookedPackages(linea.getCurrentBookedPackages() + comando.packagesCount());
        // La reserva se inserta en la misma transacción que el contador. Si otro comando del mismo envío ganó la
        // carrera, la clave primaria falla, esta transacción se revierte y el reintento devuelve la reserva existente.
        ReservaCapacidad reserva = existente != null ? existente : new ReservaCapacidad(comando.shipmentId());
        reserva.setCapacityId(Objects.requireNonNull(linea.getId(), "La línea de capacidad no tiene id"));
        reserva.setPaquetes(comando.packagesCount());
        reserva.setVehicleType(linea.getVehicleType().name());
        reserva.setEstado(EstadoReserva.ACTIVA);
        reserva.setReservaCommandId(comando.commandId());
        reserva.setLiberacionCommandId(null);
        reserva.setCreadaEn(Instant.now());
        reserva.setLiberadaEn(null);
        reservas.saveAndFlush(reserva);

        return new ResultadoCapacidad(
            comando.commandId(),
            comando.shipmentId(),
            comando.serviceId(),
            EstadoCapacidad.RESERVADA,
            linea.getVehicleType().name(),
            linea.getAvailablePackages(),
            "Capacidad reservada"
        );
    }

    private ResultadoCapacidad liberar(ComandoCapacidad comando) {
        ReservaCapacidad reserva = reservas.findLockedByShipmentId(comando.shipmentId()).orElse(null);
        if (reserva == null || reserva.getEstado() != EstadoReserva.ACTIVA) {
            return new ResultadoCapacidad(
                comando.commandId(),
                comando.shipmentId(),
                comando.serviceId(),
                EstadoCapacidad.LIBERADA,
                reserva != null ? reserva.getVehicleType() : null,
                0,
                "Sin reserva activa para el envío: no hubo cambios"
            );
        }

        FleetCapacity linea = capacidades.findLockedById(reserva.getCapacityId()).orElse(null);
        if (linea != null) {
            linea.setCurrentBookedPackages(Math.max(linea.getCurrentBookedPackages() - reserva.getPaquetes(), 0));
        }
        reserva.setEstado(EstadoReserva.LIBERADA);
        reserva.setLiberacionCommandId(comando.commandId());
        reserva.setLiberadaEn(Instant.now());
        reservas.save(reserva);

        return new ResultadoCapacidad(
            comando.commandId(),
            comando.shipmentId(),
            comando.serviceId(),
            EstadoCapacidad.LIBERADA,
            reserva.getVehicleType(),
            linea != null ? linea.getAvailablePackages() : 0,
            "Capacidad liberada"
        );
    }

    /**
     * Línea del vehículo pedido si cabe; si no, la primera de la zona con cupo. Las candidatas se bloquean en una
     * sola consulta ordenada por id, así dos comandos concurrentes no se bloquean entre sí en orden distinto.
     */
    private FleetCapacity seleccionarLinea(ComandoCapacidad comando, ZoneType zona) {
        VehicleType preferida = comando.vehicleType() != null ? VehicleType.valueOf(comando.vehicleType()) : null;
        List<FleetCapacity> candidatas = capacidades.findLockedAvailable(
            comando.serviceId(), zona, comando.weightKg(), comando.volumeM3()
        );
        return candidatas.stream()
            .filter(c -> c.getVehicleType() == preferida && cabe(c, comando))
            .findFirst()
            .orElseGet(() -> candidatas.stream()
                .filter(c -> cabe(c, comando))
                .findFirst()
                .orElse(null));
    }

    private boolean cabe(FleetCapacity linea, ComandoCapacidad comando) {
        return linea.isActive()
            && linea.getAvailablePackages() >= comando.packagesCount()
            && comando.weightKg() <= linea.getMaxWeightKg()
            && comando.volumeM3() <= linea.getMaxVolumeM3();
    }

    /** La disponibilidad cambió: se descartan las vistas cacheadas, pero solo cuando la transacción ya confirmó. */
    private void invalidarCacheTrasCommit(long serviceId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    invalidarCache(serviceId);
                }
            });
        } else {
            invalidarCache(serviceId);
        }
    }

    private void invalidarCache(long serviceId) {
        java.util.Optional.ofNullable(cacheManager.getCache("catalog_service_details")).ifPresent(c -> c.evict(serviceId));
        java.util.Optional.ofNullable(cacheManager.getCache("catalog_services")).ifPresent(Cache::clear);
    }

    private ResultadoCapacidad aResultado(RegistroComandoCapacidad registro, long serviceId) {
        return new ResultadoCapacidad(
            registro.getCommandId(),
            registro.getShipmentId(),
            serviceId,
            EstadoCapacidad.valueOf(registro.getResultado()),
            registro.getVehicleType(),
            registro.getCapacidadRestante(),
            registro.getDetalle()
        );
    }
}
