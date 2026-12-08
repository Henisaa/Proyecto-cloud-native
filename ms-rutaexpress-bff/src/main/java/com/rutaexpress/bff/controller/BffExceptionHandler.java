package com.rutaexpress.bff.controller;

import com.rutaexpress.bff.service.DownstreamException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;
import java.util.UUID;

/**
 * Formato de error único del BFF (ProblemDetail). Cuando un microservicio responde con error, su código y su
 * cuerpo se reenvían tal cual: la interfaz muestra el mensaje exacto del backend.
 */
@RestControllerAdvice
public class BffExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(BffExceptionHandler.class);

    @ExceptionHandler(DownstreamException.class)
    public ResponseEntity<Object> servicioInterno(DownstreamException ex, HttpServletRequest request) {
        String cuerpo = ex.getBody() != null ? ex.getBody().trim() : null;
        if (cuerpo != null && !cuerpo.isEmpty() && (cuerpo.startsWith("{") || cuerpo.startsWith("["))) {
            return ResponseEntity.status(ex.getStatus()).contentType(MediaType.APPLICATION_JSON).body(cuerpo);
        }
        String detalle = switch (ex.getStatus().value()) {
            case 503 -> "El servicio " + ex.getServicio() + " no está disponible; reintente en unos segundos";
            case 504 -> "El servicio " + ex.getServicio() + " tardó demasiado en responder";
            default -> "El servicio " + ex.getServicio() + " respondió con un error";
        };
        return problema(HttpStatus.valueOf(ex.getStatus().value()), detalle, request, null);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Object> cuerpoIlegible(HttpMessageNotReadableException ex, HttpServletRequest request) {
        return problema(HttpStatus.BAD_REQUEST, "El cuerpo de la solicitud no es un JSON válido", request, null);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<Object> parametroInvalido(Exception ex, HttpServletRequest request) {
        return problema(HttpStatus.BAD_REQUEST, "Parámetro de la solicitud ausente o con un tipo inválido", request, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Object> metodoNoPermitido(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return problema(HttpStatus.METHOD_NOT_ALLOWED, "Método HTTP no permitido para esta ruta", request, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Object> rutaInexistente(NoResourceFoundException ex, HttpServletRequest request) {
        return problema(HttpStatus.NOT_FOUND, "Ruta inexistente", request, null);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Object> conEstado(ResponseStatusException ex, HttpServletRequest request) {
        return problema(
                HttpStatus.valueOf(ex.getStatusCode().value()),
                ex.getReason() != null ? ex.getReason() : "Solicitud no válida",
                request,
                null
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Object> prohibido(AccessDeniedException ex, HttpServletRequest request) {
        return problema(HttpStatus.FORBIDDEN, "No tiene los roles requeridos para esta operación", request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> inesperado(Exception ex, HttpServletRequest request) {
        String correlacion = UUID.randomUUID().toString();
        log.error("Error inesperado [{}] en {}", correlacion, request.getRequestURI(), ex);
        return problema(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Error interno. Indique el código " + correlacion + " a soporte.",
                request,
                correlacion
        );
    }

    private ResponseEntity<Object> problema(
            HttpStatus status,
            String detalle,
            HttpServletRequest request,
            String correlacion
    ) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalle);
        problema.setTitle(status.getReasonPhrase());
        problema.setInstance(URI.create(request.getRequestURI()));
        // Los mismos datos con los nombres del formato anterior, para los clientes que aún los leen.
        problema.setProperty("error", status.getReasonPhrase());
        problema.setProperty("message", detalle);
        if (correlacion != null) {
            problema.setProperty("correlationId", correlacion);
        }
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problema);
    }
}
