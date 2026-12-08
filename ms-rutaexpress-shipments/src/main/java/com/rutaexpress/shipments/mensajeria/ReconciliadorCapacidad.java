package com.rutaexpress.shipments.mensajeria;

import com.rutaexpress.shipments.cliente.CatalogoCliente;
import com.rutaexpress.shipments.dominio.Envio;
import com.rutaexpress.shipments.dominio.EnvioRepositorio;
import com.rutaexpress.shipments.dominio.EstadoCapacidad;
import com.rutaexpress.shipments.dominio.EstadoEnvio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Reconciliación de la capacidad (P1-05). Los comandos hacia catalog se publican fuera de la transacción de los
 * consumidores; si el broker falla justo ahí, el cupo quedaría tomado. Cada minuto se revisa y se reenvía, de forma
 * idempotente (mismos commandId), lo que quedó sin resolver:
 *  - envíos CANCELADO con el cupo RESERVADA o LIBERACION_PENDIENTE: se reenvía la liberación;
 *  - envíos ACEPTADO con la reserva PENDIENTE sin respuesta: se reenvía el comando de reserva.
 */
@Component
@ConditionalOnProperty(name = "app.rabbit.enabled", havingValue = "true", matchIfMissing = true)
public class ReconciliadorCapacidad {

    private static final Logger log = LoggerFactory.getLogger(ReconciliadorCapacidad.class);

    private final EnvioRepositorio envios;
    private final MensajeriaPublicador mensajeria;
    private final CatalogoCliente catalogo;
    private final long antiguedadMinimaSegundos;

    public ReconciliadorCapacidad(
            EnvioRepositorio envios,
            MensajeriaPublicador mensajeria,
            CatalogoCliente catalogo,
            @Value("${app.reconciliation.min-age-seconds:120}") long antiguedadMinimaSegundos
    ) {
        this.envios = envios;
        this.mensajeria = mensajeria;
        this.catalogo = catalogo;
        this.antiguedadMinimaSegundos = antiguedadMinimaSegundos;
    }

    @Scheduled(
            fixedDelayString = "${app.reconciliation.interval-ms:60000}",
            initialDelayString = "${app.reconciliation.initial-delay-ms:60000}"
    )
    public void reconciliar() {
        if (!catalogo.isHabilitado()) {
            return;
        }
        Instant limite = Instant.now().minus(Duration.ofSeconds(antiguedadMinimaSegundos));

        List<Envio> cancelados = envios.canceladosConCupoTomado(
                EstadoEnvio.CANCELADO,
                List.of(EstadoCapacidad.RESERVADA, EstadoCapacidad.LIBERACION_PENDIENTE),
                limite
        );
        for (Envio envio : cancelados) {
            String commandId = envio.getCapacityStatus() == EstadoCapacidad.LIBERACION_PENDIENTE
                    ? IdsComando.compensacion(envio.getLastReserveCommandId() != null ? envio.getLastReserveCommandId() : envio.getId())
                    : IdsComando.liberacionPorCancelacion(envio.getId());
            reenviar(envio, "liberación", () -> mensajeria.solicitarLiberacion(envio, commandId));
        }

        List<Envio> pendientes = envios.reservasSinRespuesta(EstadoEnvio.ACEPTADO, EstadoCapacidad.PENDIENTE, limite);
        for (Envio envio : pendientes) {
            String commandId = envio.getLastReserveCommandId();
            if (commandId == null) {
                continue;
            }
            reenviar(envio, "reserva", () -> mensajeria.solicitarReserva(envio, commandId));
        }
    }

    private void reenviar(Envio envio, String tipo, Runnable accion) {
        try {
            accion.run();
            // Se marca la hora para no reenviar el mismo comando en cada pasada mientras catalog se recupera.
            envio.setUpdatedAt(Instant.now());
            envios.save(envio);
            log.info("Reconciliación: {} reenviada para el envío {}", tipo, envio.getId());
        } catch (OptimisticLockingFailureException ex) {
            log.debug("Reconciliación: el envío {} cambió durante la revisión; se revisa en la próxima pasada", envio.getId());
        } catch (RuntimeException ex) {
            log.warn("Reconciliación: no se pudo reenviar la {} del envío {}: {}", tipo, envio.getId(), ex.getMessage());
        }
    }
}
