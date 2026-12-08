package com.rutaexpress.shipments.mensajeria;

import com.rutaexpress.shipments.dominio.Envio;
import com.rutaexpress.shipments.dominio.EnvioRepositorio;
import com.rutaexpress.shipments.dominio.EstadoCapacidad;
import com.rutaexpress.shipments.dominio.EstadoEnvio;
import com.rutaexpress.shipments.dominio.RegistroAuditoriaEnvio;
import com.rutaexpress.shipments.dominio.RegistroAuditoriaRepositorio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Objects;

/**
 * Aplica en la base de shipments lo que llega por la cola de auditoría:
 *  - shipment.status.* -> traza de auditoría local (idempotente por eventId).
 *  - catalog.capacity.* -> actualiza el estado de la reserva del envío.
 *
 * Los resultados de capacidad son idempotentes y tolerantes al desorden:
 *  1. Se comprueba primero el eventId: un evento ya registrado termina sin cambios.
 *  2. Solo se aceptan transiciones válidas (PENDIENTE -> RESERVADA/RECHAZADA; RESERVADA o LIBERACION_PENDIENTE
 *     -> LIBERADA). El resto se registra en la auditoría como ignorado.
 *  3. Un resultado de reserva de un comando anterior al último (lastReserveCommandId) se descarta.
 */
@Service
public class AuditoriaEnvioService {

    private static final Logger log = LoggerFactory.getLogger(AuditoriaEnvioService.class);

    private final EnvioRepositorio envios;
    private final RegistroAuditoriaRepositorio registros;

    public AuditoriaEnvioService(EnvioRepositorio envios, RegistroAuditoriaRepositorio registros) {
        this.envios = envios;
        this.registros = registros;
    }

    @Transactional
    public void registrarEstado(JsonNode sobre, String clave) {
        String eventId = eventId(sobre);
        if (registros.existsById(eventId)) {
            return;
        }
        JsonNode payload = sobre.path("payload");
        String envioId = payload.path("shipmentId").asText("");
        if (envioId.isBlank()) {
            throw new MensajeNoRecuperableException("El evento " + eventId + " no indica el envío");
        }
        String detalle = "estado=" + payload.path("status").asText("") + " actor=" + payload.path("actor").asText("");
        registros.save(new RegistroAuditoriaEnvio(
                eventId,
                envioId,
                sobre.path("type").asText(clave),
                clave,
                recortar(detalle, 250),
                instante(sobre.path("timestamp").asText("")),
                Instant.now()
        ));
    }

    @Transactional
    public ResultadoAplicado aplicarResultadoCapacidad(JsonNode sobre, String clave) {
        String eventId = eventId(sobre);
        if (registros.existsById(eventId)) {
            log.info("Resultado de capacidad {} ya procesado: se ignora", eventId);
            return new ResultadoAplicado(AccionPosterior.NINGUNA);
        }
        JsonNode payload = sobre.path("payload");
        String envioId = payload.path("shipmentId").asText("");
        String resultado = payload.path("result").asText("");
        Envio envio = envios.findById(envioId).orElseThrow(() ->
                new MensajeNoRecuperableException("Resultado de capacidad (" + clave + ") para un envío inexistente: '" + envioId + "'")
        );
        String comandoOrigen = IdsComando.commandIdDeResultado(eventId);

        AccionPosterior accion = AccionPosterior.NINGUNA;
        String detalle = "capacidad=" + resultado;
        switch (resultado) {
            case "RESERVADA", "RECHAZADA" -> {
                boolean vigente = envio.getLastReserveCommandId() == null
                        || Objects.equals(envio.getLastReserveCommandId(), comandoOrigen);
                if (envio.getCapacityStatus() != EstadoCapacidad.PENDIENTE || !vigente) {
                    detalle += " ignorado (capacidad actual " + envio.getCapacityStatus() + (vigente ? "" : ", comando anterior") + ")";
                } else if ("RESERVADA".equals(resultado)) {
                    envio.setCapacityReserved(true);
                    JsonNode vehicleTypeNode = payload.get("vehicleType");
                    if (vehicleTypeNode != null && !vehicleTypeNode.isNull()) {
                        envio.setVehicleType(vehicleTypeNode.asText());
                    }
                    if (envio.getStatus() == EstadoEnvio.CANCELADO) {
                        // La reserva llegó después de cancelar: el cupo se devuelve. El estado se guarda en esta misma
                        // transacción, así la compensación no se pierde aunque falle la publicación posterior.
                        envio.setCapacityStatus(EstadoCapacidad.LIBERACION_PENDIENTE);
                        accion = AccionPosterior.COMPENSAR;
                    } else {
                        envio.setCapacityStatus(EstadoCapacidad.RESERVADA);
                    }
                    envio.setUpdatedAt(Instant.now());
                } else {
                    envio.setCapacityStatus(EstadoCapacidad.RECHAZADA);
                    envio.setCapacityReserved(false);
                    envio.setUpdatedAt(Instant.now());
                    if (envio.getStatus() != EstadoEnvio.CANCELADO) {
                        accion = AccionPosterior.NOTIFICAR_RECHAZO;
                    }
                }
            }
            case "LIBERADA" -> {
                if (envio.getCapacityStatus() == EstadoCapacidad.RESERVADA
                        || envio.getCapacityStatus() == EstadoCapacidad.LIBERACION_PENDIENTE) {
                    envio.setCapacityStatus(EstadoCapacidad.LIBERADA);
                    envio.setCapacityReserved(false);
                    envio.setUpdatedAt(Instant.now());
                } else {
                    detalle += " ignorado (capacidad actual " + envio.getCapacityStatus() + ")";
                }
            }
            default -> throw new MensajeNoRecuperableException("Resultado de capacidad desconocido: '" + resultado + "'");
        }

        envios.save(envio);
        registros.save(new RegistroAuditoriaEnvio(
                eventId,
                envioId,
                sobre.path("type").asText(clave),
                clave,
                recortar(detalle, 250),
                instante(sobre.path("timestamp").asText("")),
                Instant.now()
        ));
        return new ResultadoAplicado(accion, accion != AccionPosterior.NINGUNA ? envio : null, eventId);
    }

    private String eventId(JsonNode sobre) {
        String id = sobre.path("eventId").asText("");
        if (id.isBlank()) {
            throw new MensajeNoRecuperableException("El evento no trae eventId");
        }
        return id;
    }

    private Instant instante(String texto) {
        try {
            return Instant.parse(texto);
        } catch (DateTimeParseException ex) {
            return Instant.now();
        }
    }

    private String recortar(String texto, int maxLen) {
        return texto.length() <= maxLen ? texto : texto.substring(0, maxLen);
    }
}
