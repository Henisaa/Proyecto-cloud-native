package com.rutaexpress.shipments.controlador;

import com.rutaexpress.shipments.cliente.CapacidadNoDisponibleException;
import com.rutaexpress.shipments.cliente.CatalogoNoDisponibleException;
import com.rutaexpress.shipments.cliente.ServicioCatalogoNoEncontradoException;
import com.rutaexpress.shipments.dominio.ErrorResponse;
import com.rutaexpress.shipments.mensajeria.MensajeriaNoDisponibleException;
import com.rutaexpress.shipments.servicio.EnvioNoEncontradoException;
import com.rutaexpress.shipments.servicio.TransicionInvalidaException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Traduce cada excepción a un código HTTP estable. Los errores inesperados responden 500 con un mensaje genérico
 * y un identificador de correlación; el detalle solo va al log.
 */
@RestControllerAdvice
public class ManejadorGlobalExcepciones {

    private static final Logger log = LoggerFactory.getLogger(ManejadorGlobalExcepciones.class);

    @ExceptionHandler({EnvioNoEncontradoException.class, ServicioCatalogoNoEncontradoException.class})
    public ResponseEntity<ErrorResponse> noEncontrado(RuntimeException ex, HttpServletRequest request) {
        return respuesta(HttpStatus.NOT_FOUND, "Not Found", ex.getMessage(), request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> rutaInexistente(NoResourceFoundException ex, HttpServletRequest request) {
        return respuesta(HttpStatus.NOT_FOUND, "Not Found", "Ruta inexistente", request);
    }

    @ExceptionHandler({CapacidadNoDisponibleException.class, TransicionInvalidaException.class})
    public ResponseEntity<ErrorResponse> conflicto(RuntimeException ex, HttpServletRequest request) {
        return respuesta(HttpStatus.CONFLICT, "Conflict", ex.getMessage(), request);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> conflictoDeVersion(OptimisticLockingFailureException ex, HttpServletRequest request) {
        log.warn("Conflicto de versión en {}: {}", request.getRequestURI(), ex.getMessage());
        return respuesta(HttpStatus.CONFLICT, "Conflict", "El envío cambió mientras se procesaba; recargue e intente de nuevo", request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> integridad(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Violación de integridad en {}: {}", request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        return respuesta(HttpStatus.CONFLICT, "Conflict", "La operación viola una restricción de datos", request);
    }

    @ExceptionHandler({
            IllegalArgumentException.class,
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class
    })
    public ResponseEntity<ErrorResponse> solicitudInvalida(Exception ex, HttpServletRequest request) {
        String mensaje;
        if (ex instanceof IllegalArgumentException) {
            mensaje = ex.getMessage();
        } else if (ex instanceof HttpMessageNotReadableException) {
            mensaje = "El cuerpo de la solicitud no es un JSON válido";
        } else if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
            mensaje = "El parámetro '" + mismatch.getName() + "' tiene un tipo o formato inválido";
        } else if (ex instanceof MissingServletRequestParameterException missing) {
            mensaje = "Falta el parámetro obligatorio '" + missing.getParameterName() + "'";
        } else {
            mensaje = null;
        }
        return respuesta(HttpStatus.BAD_REQUEST, "Bad Request", mensaje, request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> metodoNoPermitido(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return respuesta(HttpStatus.METHOD_NOT_ALLOWED, "Method Not Allowed", "Método HTTP no permitido para esta ruta", request);
    }

    @ExceptionHandler(CatalogoNoDisponibleException.class)
    public ResponseEntity<ErrorResponse> catalogoCaido(CatalogoNoDisponibleException ex, HttpServletRequest request) {
        log.warn("Catálogo no disponible: {}", ex.getMessage());
        return respuesta(HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable", "El catálogo no está disponible; reintente en unos segundos", request);
    }

    @ExceptionHandler(MensajeriaNoDisponibleException.class)
    public ResponseEntity<ErrorResponse> mensajeriaCaida(MensajeriaNoDisponibleException ex, HttpServletRequest request) {
        log.warn("Mensajería no disponible: {}", ex.getMessage());
        return respuesta(HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable", "La mensajería no está disponible; la operación no se realizó, reintente", request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> prohibido(AccessDeniedException ex, HttpServletRequest request) {
        return respuesta(HttpStatus.FORBIDDEN, "Forbidden", "No tiene los roles requeridos para esta operación", request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> validacion(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> errores = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errores.put(fieldError.getField(), fieldError.getDefaultMessage() != null ? fieldError.getDefaultMessage() : "inválido");
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ErrorResponse.withValidationErrors(
                        400,
                        "Bad Request",
                        "Error de validación en la petición",
                        request.getRequestURI(),
                        errores
                ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> generico(Exception ex, HttpServletRequest request) {
        String correlacion = UUID.randomUUID().toString();
        log.error("Error inesperado [{}] en {}: {}", correlacion, request.getRequestURI(), ex.getMessage(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ErrorResponse.withCorrelationId(
                        500,
                        "Internal Server Error",
                        "Error interno. Indique el código " + correlacion + " a soporte.",
                        request.getRequestURI(),
                        correlacion
                ));
    }

    private ResponseEntity<ErrorResponse> respuesta(
            HttpStatus status,
            String error,
            String mensaje,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ErrorResponse.of(
                        status.value(),
                        error,
                        mensaje != null ? mensaje : error,
                        request.getRequestURI()
                ));
    }
}
