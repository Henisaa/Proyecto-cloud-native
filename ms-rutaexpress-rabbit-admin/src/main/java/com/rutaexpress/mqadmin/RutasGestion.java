package com.rutaexpress.mqadmin;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.springframework.web.util.UriUtils;

/** Rutas de la API de gestión con los segmentos codificados (el vhost "/" viaja como %2F). */
public final class RutasGestion {

    private RutasGestion() {
    }

    public static String ruta(String... partes) {
        return "/" + Arrays.stream(partes)
                .map(RutasGestion::codificar)
                .collect(Collectors.joining("/"));
    }

    public static String colasDelVhost(String vhost) {
        return ruta("api", "queues", vhost);
    }

    public static String cola(String vhost, String nombre) {
        return ruta("api", "queues", vhost, nombre);
    }

    public static String exchangesDelVhost(String vhost) {
        return ruta("api", "exchanges", vhost);
    }

    public static String exchange(String vhost, String nombre) {
        return ruta("api", "exchanges", vhost, nombre);
    }

    public static String enlacesDelVhost(String vhost) {
        return ruta("api", "bindings", vhost);
    }

    public static String enlacesDeOrigen(String vhost, String origen) {
        return ruta("api", "exchanges", vhost, origen, "bindings", "source");
    }

    public static String politica(String vhost, String nombre) {
        return ruta("api", "policies", vhost, nombre);
    }

    public static String politicasDelVhost(String vhost) {
        return ruta("api", "policies", vhost);
    }

    private static String codificar(String valor) {
        return UriUtils.encodePathSegment(valor, StandardCharsets.UTF_8);
    }
}
