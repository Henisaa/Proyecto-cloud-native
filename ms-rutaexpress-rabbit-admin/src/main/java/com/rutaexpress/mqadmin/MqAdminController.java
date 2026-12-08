package com.rutaexpress.mqadmin;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API de administración del clúster RabbitMQ. Solo el rol Admin (ver SeguridadConfig). */
@RestController
@RequestMapping("/api/mq-admin")
public class MqAdminController {

    private final MqAdminService monitor;
    private final RabbitAdminService admin;

    public MqAdminController(MqAdminService monitor, RabbitAdminService admin) {
        this.monitor = monitor;
        this.admin = admin;
    }

    @GetMapping("/cluster")
    public List<Map<String, Object>> cluster() {
        return monitor.cluster();
    }

    @GetMapping("/queues")
    public List<Map<String, Object>> queues() {
        return monitor.colas();
    }

    @GetMapping("/alerts")
    public List<Map<String, Object>> alerts() {
        return monitor.alertas();
    }

    @GetMapping("/metrics")
    public Map<String, Object> metrics() {
        return monitor.metricas();
    }

    @GetMapping("/exchanges")
    public List<Map<String, Object>> exchanges() {
        return admin.exchanges();
    }

    @GetMapping("/bindings")
    public List<Map<String, Object>> bindings() {
        return admin.enlaces();
    }

    @GetMapping("/policies")
    public List<Map<String, Object>> policies() {
        return admin.politicas();
    }

    @PostMapping("/topology")
    public Map<String, Object> reconcile() {
        return admin.reconciliar();
    }

    @PutMapping("/retention")
    public RetentionRequest retention(@Valid @RequestBody RetentionRequest request) {
        return monitor.aplicarRetencion(request);
    }

    @PostMapping("/queues")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> crearCola(@Valid @RequestBody CrearColaRequest request) {
        return admin.crearCola(request);
    }

    @DeleteMapping("/queues/{name}")
    public Map<String, Object> eliminarCola(
            @PathVariable("name") String name,
            @RequestParam(value = "force", defaultValue = "false") boolean force
    ) {
        return admin.eliminarCola(name, force);
    }

    @PostMapping("/exchanges")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> crearExchange(@Valid @RequestBody CrearExchangeRequest request) {
        return admin.crearExchange(request);
    }

    @DeleteMapping("/exchanges/{name}")
    public Map<String, Object> eliminarExchange(
            @PathVariable("name") String name,
            @RequestParam(value = "force", defaultValue = "false") boolean force
    ) {
        return admin.eliminarExchange(name, force);
    }

    @PostMapping("/bindings")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> crearEnlace(@Valid @RequestBody CrearBindingRequest request) {
        return admin.crearEnlace(request);
    }

    @DeleteMapping("/bindings")
    public Map<String, Object> eliminarEnlace(
            @RequestParam("source") String source,
            @RequestParam("destination") String destination,
            @RequestParam(value = "destinationType", defaultValue = "queue") String destinationType,
            @RequestParam(value = "routingKey", defaultValue = "") String routingKey,
            @RequestParam(value = "force", defaultValue = "false") boolean force
    ) {
        return admin.eliminarEnlace(source, destination, destinationType, routingKey, force);
    }

    @PostMapping("/exchanges/{name}/messages")
    public Map<String, Object> publicarMensaje(
            @PathVariable("name") String name,
            @Valid @RequestBody PublicarMensajeRequest request
    ) {
        return admin.publicarMensaje(name, request);
    }
}
