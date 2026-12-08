package com.rutaexpress.bff.service;

import org.springframework.http.HttpStatusCode;

/**
 * Un microservicio interno respondió con error (o no respondió). Conserva el código y el cuerpo originales para que
 * la interfaz muestre el mensaje exacto del backend en vez de un texto genérico.
 */
public class DownstreamException extends RuntimeException {

    private final HttpStatusCode status;
    private final String body;
    private final String servicio;

    public DownstreamException(HttpStatusCode status, String body, String servicio) {
        this(status, body, servicio, null);
    }

    public DownstreamException(HttpStatusCode status, String body, String servicio, Throwable cause) {
        super(servicio + " respondió " + status.value(), cause);
        this.status = status;
        this.body = body;
        this.servicio = servicio;
    }

    public HttpStatusCode getStatus() {
        return status;
    }

    public String getBody() {
        return body;
    }

    public String getServicio() {
        return servicio;
    }
}
