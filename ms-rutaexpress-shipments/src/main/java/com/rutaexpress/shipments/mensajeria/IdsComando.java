package com.rutaexpress.shipments.mensajeria;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Identificadores deterministas de los comandos de liberación. Un UUID basado en nombre (versión 3) siempre mide
 * 36 caracteres y es igual en cada reintento: reenviar la liberación nunca descuenta dos veces en catalog.
 */
public final class IdsComando {

    private static final String SUFIJO_RESULTADO = ":resultado";

    private IdsComando() {
    }

    /** Liberación pedida al cancelar un envío con el cupo reservado. */
    public static String liberacionPorCancelacion(String envioId) {
        return uuid("liberar:" + envioId);
    }

    /** Compensación de una reserva que llegó después de cancelar; deriva del commandId de la reserva. */
    public static String compensacion(String reservaCommandId) {
        return uuid("compensacion:" + reservaCommandId);
    }

    /** Aviso al cliente de que su reserva fue rechazada; deriva del evento de resultado. */
    public static String avisoRechazo(String eventIdResultado) {
        return uuid("rechazo:" + eventIdResultado);
    }

    /** El eventId de un resultado de catalog es "<commandId>:resultado". */
    public static String commandIdDeResultado(String eventId) {
        if (eventId != null && eventId.endsWith(SUFIJO_RESULTADO)) {
            return eventId.substring(0, eventId.length() - SUFIJO_RESULTADO.length());
        }
        return eventId;
    }

    private static String uuid(String texto) {
        return UUID.nameUUIDFromBytes(texto.getBytes(StandardCharsets.UTF_8)).toString();
    }
}
