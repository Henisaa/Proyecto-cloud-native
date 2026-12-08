package com.rutaexpress.mqadmin;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Monitoreo y políticas de retención del clúster: colas de la topología, DLQ con alerta,
 * métricas agregadas y políticas que limitan tamaño y expiración de los mensajes.
 */
@Service
public class MqAdminService {

    private static final Logger log = LoggerFactory.getLogger(MqAdminService.class);

    private final ClienteGestion cliente;
    private final RabbitTopology topologia;
    private final String vhost;
    private final int umbralAlerta;
    private final Map<String, AtomicLong> profundidadDlq = new ConcurrentHashMap<>();

    public MqAdminService(
            ClienteGestion cliente,
            RabbitTopology topologia,
            MeterRegistry registro,
            @Value("${spring.rabbitmq.virtual-host:/}") String vhost,
            @Value("${app.mq.alert-threshold:1}") int umbralAlerta
    ) {
        this.cliente = cliente;
        this.topologia = topologia;
        this.vhost = vhost;
        this.umbralAlerta = umbralAlerta;

        for (String dlq : topologia.dlqs()) {
            AtomicLong valor = new AtomicLong();
            profundidadDlq.put(dlq, valor);
            registro.gauge("rutaexpress.mq.dlq.depth", List.of(Tag.of("queue", dlq)), valor);
        }
    }

    @Scheduled(fixedDelayString = "${app.mq.poll-interval-ms:30000}", initialDelay = 10000)
    public void monitorizar() {
        try {
            for (Map<String, Object> alerta : alertas()) {
                log.warn("DLQ {} tiene {} mensajes pendientes", alerta.get("name"), alerta.get("messages"));
            }
        } catch (BrokerNoDisponibleException ex) {
            log.warn("No se pudo muestrear RabbitMQ: {}", ex.getMessage());
        }
    }

    /** Resumen por nodo: nombre, si corre, memoria y disco con sus alarmas, y tiempo activo. */
    public List<Map<String, Object>> cluster() {
        List<?> raw = cliente.obtener("/api/nodes", List.class);
        if (raw == null) {
            return List.of();
        }
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (Object item : raw) {
            if (item instanceof Map<?, ?> it) {
                Map<String, Object> nodo = new LinkedHashMap<>();
                nodo.put("name", it.get("name"));
                nodo.put("running", Boolean.TRUE.equals(it.get("running")));
                nodo.put("memUsed", it.get("mem_used"));
                nodo.put("memLimit", it.get("mem_limit"));
                nodo.put("memAlarm", Boolean.TRUE.equals(it.get("mem_alarm")));
                nodo.put("diskFree", it.get("disk_free"));
                nodo.put("diskFreeLimit", it.get("disk_free_limit"));
                nodo.put("diskFreeAlarm", Boolean.TRUE.equals(it.get("disk_free_alarm")));
                nodo.put("uptimeMs", it.get("uptime"));
                resultado.add(nodo);
            }
        }
        return resultado;
    }

    /**
     * Colas de la topología fija (una no declarada aparece con declared=false) y las demás colas del vhost, como las
     * que crea la API. Sin estas últimas, una cola recién creada no aparecería nunca en el listado.
     */
    public List<Map<String, Object>> colas() {
        List<String> todas = new ArrayList<>(topologia.colasDeMonitoreo());
        todas.addAll(otrasColas());
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (String nombre : todas) {
            Map<?, ?> datos = cliente.objeto(RutasGestion.cola(vhost, nombre));
            long mensajes = numero(datos, "messages");
            AtomicLong gauge = profundidadDlq.get(nombre);
            if (gauge != null) {
                gauge.set(mensajes);
            }
            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("name", nombre);
            fila.put("declared", datos != null);
            fila.put("messages", mensajes);
            fila.put("messagesReady", numero(datos, "messages_ready"));
            fila.put("unacknowledged", numero(datos, "messages_unacknowledged"));
            fila.put("consumers", numero(datos, "consumers"));
            fila.put("alert", nombre.endsWith(".dlq") && mensajes >= umbralAlerta);
            fila.put("arrivedTotal", llegados(datos));
            resultado.add(fila);
        }
        return resultado;
    }

    /** Colas del vhost que no son de la topología fija (las creadas desde la API), sin las internas amq.*. */
    private List<String> otrasColas() {
        Set<String> fijas = new HashSet<>(topologia.colasDeMonitoreo());
        return cliente.lista(RutasGestion.colasDelVhost(vhost)).stream()
                .map(it -> it.get("name"))
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(nombre -> !fijas.contains(nombre) && !nombre.startsWith("amq."))
                .sorted()
                .toList();
    }

    /**
     * Mensajes que han llegado a la cola desde que arrancó el nodo: los que ya confirmó su consumidor más los que
     * siguen dentro. Una DLQ consumida casi siempre muestra 0 mensajes, así que este acumulado es la métrica
     * que realmente refleja los fallos. Las estadísticas se reinician con el nodo.
     */
    private long llegados(Map<?, ?> datos) {
        Object rawStats = datos != null ? datos.get("message_stats") : null;
        Map<?, ?> estadisticas = rawStats instanceof Map<?, ?> map ? map : null;
        return numero(estadisticas, "ack") + numero(datos, "messages");
    }

    /** Llegadas por segundo en la ventana reciente de estadísticas de RabbitMQ. */
    private double tasaLlegadas(Map<?, ?> datos) {
        Object rawStats = datos != null ? datos.get("message_stats") : null;
        Map<?, ?> estadisticas = rawStats instanceof Map<?, ?> map ? map : null;
        Object rawDetalle = null;
        if (estadisticas != null) {
            rawDetalle = estadisticas.get("ack_details");
            if (rawDetalle == null) {
                rawDetalle = estadisticas.get("publish_details");
            }
        }
        Map<?, ?> detalle = rawDetalle instanceof Map<?, ?> map ? map : null;
        Object rate = detalle != null ? detalle.get("rate") : null;
        return rate instanceof Number num ? num.doubleValue() : 0.0;
    }

    public List<Map<String, Object>> alertas() {
        return colas().stream()
                .filter(cola -> Boolean.TRUE.equals(cola.get("alert")))
                .toList();
    }

    /** Totales del vhost: colas activas, mensajes pendientes, sin confirmar, consumidores y mensajes en DLQ. */
    public Map<String, Object> metricas() {
        List<Map<?, ?>> todas = cliente.lista(RutasGestion.colasDelVhost(vhost));
        List<Map<?, ?>> dlq = todas.stream()
                .filter(it -> it.get("name") instanceof String nombre && nombre.endsWith(".dlq"))
                .toList();

        List<Map<String, Object>> detalleColas = new ArrayList<>();
        for (Map<?, ?> it : todas) {
            Object dlx = null;
            if (it.get("arguments") instanceof Map<?, ?> args) {
                dlx = args.get("x-dead-letter-exchange");
            }
            if (dlx == null && it.get("effective_policy_definition") instanceof Map<?, ?> policyDef) {
                dlx = policyDef.get("dead-letter-exchange");
            }
            Map<String, Object> cola = new LinkedHashMap<>();
            cola.put("name", it.get("name"));
            cola.put("messages", numero(it, "messages"));
            cola.put("messagesReady", numero(it, "messages_ready"));
            cola.put("messagesUnacknowledged", numero(it, "messages_unacknowledged"));
            cola.put("consumers", numero(it, "consumers"));
            cola.put("policy", it.get("policy"));
            cola.put("durable", it.get("durable"));
            cola.put("deadLetterExchange", dlx);
            detalleColas.add(cola);
        }

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("activeQueues", todas.size());
        resultado.put("messagesReady", todas.stream().mapToLong(it -> numero(it, "messages_ready")).sum());
        resultado.put("messagesUnacknowledged", todas.stream().mapToLong(it -> numero(it, "messages_unacknowledged")).sum());
        resultado.put("consumers", todas.stream().mapToLong(it -> numero(it, "consumers")).sum());
        resultado.put("dlqQueues", dlq.size());
        resultado.put("dlqMessages", dlq.stream().mapToLong(it -> numero(it, "messages")).sum());
        resultado.put("dlqArrivedTotal", dlq.stream().mapToLong(this::llegados).sum());
        resultado.put("dlqArrivedRate", dlq.stream().mapToDouble(this::tasaLlegadas).sum());
        resultado.put("queues", detalleColas);
        return resultado;
    }

    /** Política para colas de trabajo (rechaza publicar al llegar al límite) y otra para DLQ (descarta lo más antiguo). */
    public RetentionRequest aplicarRetencion(RetentionRequest solicitud) {
        long commandTtlMs = solicitud.commandTtlMs();
        long dlqTtlMs = solicitud.dlqTtlMs();
        int maxLength = solicitud.maxLength();
        if (commandTtlMs < 1000L || commandTtlMs > 2_592_000_000L) {
            throw new IllegalArgumentException("commandTtlMs debe estar entre 1000 ms y 30 días");
        }
        if (dlqTtlMs < 1000L || dlqTtlMs > 2_592_000_000L) {
            throw new IllegalArgumentException("dlqTtlMs debe estar entre 1000 ms y 30 días");
        }
        if (maxLength < 1 || maxLength > 1_000_000) {
            throw new IllegalArgumentException("maxLength debe estar entre 1 y 1.000.000");
        }

        Map<String, Object> defTrabajo = new LinkedHashMap<>();
        defTrabajo.put("message-ttl", commandTtlMs);
        defTrabajo.put("max-length", maxLength);
        defTrabajo.put("overflow", "reject-publish");

        Map<String, Object> politicaTrabajo = new LinkedHashMap<>();
        politicaTrabajo.put("pattern", patron(topologia.colasDeTrabajo()));
        politicaTrabajo.put("apply-to", "queues");
        politicaTrabajo.put("priority", 10);
        politicaTrabajo.put("definition", defTrabajo);

        cliente.escribir(RutasGestion.politica(vhost, "rutaexpress.trabajo"), politicaTrabajo);

        Map<String, Object> defDlq = new LinkedHashMap<>();
        defDlq.put("message-ttl", dlqTtlMs);
        defDlq.put("max-length", maxLength);
        defDlq.put("overflow", "drop-head");

        Map<String, Object> politicaDlq = new LinkedHashMap<>();
        politicaDlq.put("pattern", patron(topologia.dlqs()));
        politicaDlq.put("apply-to", "queues");
        politicaDlq.put("priority", 10);
        politicaDlq.put("definition", defDlq);

        cliente.escribir(RutasGestion.politica(vhost, "rutaexpress.dlq"), politicaDlq);
        return solicitud;
    }

    private String patron(List<String> nombres) {
        return "^(" + nombres.stream()
                .map(n -> n.replace(".", "\\."))
                .collect(Collectors.joining("|")) + ")$";
    }

    private long numero(Map<?, ?> datos, String clave) {
        if (datos == null) {
            return 0L;
        }
        Object valor = datos.get(clave);
        return valor instanceof Number num ? num.longValue() : 0L;
    }
}
