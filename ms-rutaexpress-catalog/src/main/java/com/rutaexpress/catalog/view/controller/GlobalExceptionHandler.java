package com.rutaexpress.catalog.view.controller;

import com.rutaexpress.catalog.viewmodel.response.ErrorResponseViewModel;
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
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ErrorResponseViewModel> handleNotFound(NoSuchElementException ex, HttpServletRequest request) {
        logger.warn("Resource not found: {}", ex.getMessage());
        String message = ex.getMessage() != null ? ex.getMessage() : "Resource not found";
        return respond(HttpStatus.NOT_FOUND, message, request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponseViewModel> handleBadRequest(IllegalArgumentException ex, HttpServletRequest request) {
        logger.warn("Bad request: {}", ex.getMessage());
        boolean isConflict = ex.getMessage() != null
            && ex.getMessage().toLowerCase(Locale.ROOT).contains("already exists");
        HttpStatus status = isConflict ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
        String message = ex.getMessage() != null ? ex.getMessage() : "Invalid request argument";
        return respond(status, message, request);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponseViewModel> handleConflict(IllegalStateException ex, HttpServletRequest request) {
        logger.warn("State conflict: {}", ex.getMessage());
        String message = ex.getMessage() != null ? ex.getMessage() : "State conflict occurred";
        return respond(HttpStatus.CONFLICT, message, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponseViewModel> handleNotReadable(
        HttpMessageNotReadableException ex,
        HttpServletRequest request
    ) {
        logger.warn("Malformed JSON request: {}", ex.getMessage());
        return respond(HttpStatus.BAD_REQUEST, "Malformed or unreadable JSON request body", request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponseViewModel> handleValidation(
        MethodArgumentNotValidException ex,
        HttpServletRequest request
    ) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (ObjectError err : ex.getBindingResult().getAllErrors()) {
            String fieldName = (err instanceof FieldError fieldError) ? fieldError.getField() : err.getObjectName();
            String message = err.getDefaultMessage() != null ? err.getDefaultMessage() : "Validation failure";
            fieldErrors.put(fieldName, message);
        }

        logger.warn("Validation failed for {}: {}", request.getRequestURI(), fieldErrors);
        ErrorResponseViewModel error = new ErrorResponseViewModel(
            HttpStatus.BAD_REQUEST.value(),
            HttpStatus.BAD_REQUEST.getReasonPhrase(),
            "Validation failed for request body",
            request.getRequestURI(),
            fieldErrors
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .body(error);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponseViewModel> handleAccessDenied(
        AccessDeniedException ex,
        HttpServletRequest request
    ) {
        logger.warn("Access denied for {}: {}", request.getRequestURI(), ex.getMessage());
        return respond(
            HttpStatus.FORBIDDEN,
            "Access denied: insufficient permissions or required role missing",
            request
        );
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponseViewModel> handleAuthentication(
        AuthenticationException ex,
        HttpServletRequest request
    ) {
        logger.warn("Authentication failure for {}: {}", request.getRequestURI(), ex.getMessage());
        return respond(HttpStatus.UNAUTHORIZED, "Authentication required or invalid JWT token", request);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponseViewModel> handleOptimisticLock(
        OptimisticLockingFailureException ex,
        HttpServletRequest request
    ) {
        logger.warn("Optimistic lock conflict at {}: {}", request.getRequestURI(), ex.getMessage());
        return respond(
            HttpStatus.CONFLICT,
            "La capacidad cambió mientras se editaba; recargue e intente de nuevo",
            request
        );
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponseViewModel> handleIntegrity(
        DataIntegrityViolationException ex,
        HttpServletRequest request
    ) {
        logger.warn("Integrity violation at {}: {}", request.getRequestURI(), ex.getMessage());
        return respond(HttpStatus.CONFLICT, "La operación viola una restricción de datos", request);
    }

    @ExceptionHandler({
        MissingServletRequestParameterException.class,
        MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ErrorResponseViewModel> handleBadParameter(Exception ex, HttpServletRequest request) {
        logger.warn("Invalid parameter at {}: {}", request.getRequestURI(), ex.getMessage());
        return respond(HttpStatus.BAD_REQUEST, "Parámetro de la solicitud ausente o con un tipo inválido", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponseViewModel> handleMethodNotAllowed(
        HttpRequestMethodNotSupportedException ex,
        HttpServletRequest request
    ) {
        return respond(HttpStatus.METHOD_NOT_ALLOWED, "Método HTTP no permitido para esta ruta", request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponseViewModel> handleNoResource(
        NoResourceFoundException ex,
        HttpServletRequest request
    ) {
        return respond(HttpStatus.NOT_FOUND, "Ruta inexistente", request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseViewModel> handleGeneric(Exception ex, HttpServletRequest request) {
        String correlationId = UUID.randomUUID().toString();
        logger.error("Internal error [{}] at {}: {}", correlationId, request.getRequestURI(), ex.getMessage(), ex);
        return respond(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "Error interno. Referencia para soporte: " + correlationId,
            request
        );
    }

    private ResponseEntity<ErrorResponseViewModel> respond(
        HttpStatus status,
        String message,
        HttpServletRequest request
    ) {
        ErrorResponseViewModel error = new ErrorResponseViewModel(
            status.value(),
            status.getReasonPhrase(),
            message,
            request.getRequestURI()
        );
        return ResponseEntity.status(status)
            .contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .body(error);
    }
}
