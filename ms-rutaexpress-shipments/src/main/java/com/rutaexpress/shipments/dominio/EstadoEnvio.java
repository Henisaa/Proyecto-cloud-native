package com.rutaexpress.shipments.dominio;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Máquina de estados del envío.
 * Regla del caso: no se puede pasar a EN_RUTA sin haber pasado por ACEPTADO.
 * Regla de capacidad: de ACEPTADO a EN_BODEGA solo se pasa con la capacidad confirmada (RESERVADA).
 */
public enum EstadoEnvio {
    CREADO,
    ACEPTADO,
    EN_BODEGA,
    EN_RUTA,
    ENTREGADO,
    CANCELADO;

    public boolean puedeTransicionarA(EstadoEnvio nuevo) {
        return switch (this) {
            case CREADO -> nuevo == ACEPTADO || nuevo == CANCELADO;
            case ACEPTADO -> nuevo == EN_BODEGA || nuevo == CANCELADO;
            case EN_BODEGA -> nuevo == EN_RUTA || nuevo == CANCELADO;
            case EN_RUTA -> nuevo == ENTREGADO;
            case ENTREGADO, CANCELADO -> false;
        };
    }

    /** Transiciones válidas según el diagrama de estados, sin mirar la capacidad. */
    public List<EstadoEnvio> transicionesPermitidas() {
        return Arrays.stream(values())
                .filter(this::puedeTransicionarA)
                .toList();
    }

    /** Transiciones que realmente se pueden hacer hoy: el despacho exige la capacidad confirmada. */
    public List<EstadoEnvio> transicionesPermitidas(EstadoCapacidad capacidad) {
        return transicionesPermitidas().stream()
                .filter(destino -> !(this == ACEPTADO && destino == EN_BODEGA) || capacidad.isPermiteDespacho())
                .toList();
    }

    public boolean isEsFinal() {
        return this == ENTREGADO || this == CANCELADO;
    }

    public static EstadoEnvio desde(String valor) {
        String trimmed = valor != null ? valor.trim() : "";
        for (EstadoEnvio estado : values()) {
            if (estado.name().equalsIgnoreCase(trimmed)) {
                return estado;
            }
        }
        String permitidos = Arrays.stream(values())
                .map(Enum::name)
                .collect(Collectors.joining(", "));
        throw new IllegalArgumentException(
                "Estado de envío inválido: '" + valor + "'. Valores permitidos: " + permitidos
        );
    }
}
