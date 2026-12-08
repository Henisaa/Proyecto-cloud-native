package com.rutaexpress.mqadmin;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.ShutdownSignalException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Binding.DestinationType;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.HeadersExchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Lógica de administración de la topología: crea y elimina colas, exchanges y enlaces,
 * valida cada entrada antes de tocar el broker y traduce los errores a mensajes claros.
 */
@Service
public class RabbitAdminService {

    private static final Pattern NOMBRE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]*$");
    private static final Pattern CLAVE = Pattern.compile("^[A-Za-z0-9*#._-]*$");
    private static final Set<String> TIPOS_EXCHANGE = Set.of("direct", "topic", "fanout", "headers");
    private static final Set<String> TIPOS_DESTINO = Set.of("queue", "exchange");
    private static final Set<String> OVERFLOW = Set.of("reject-publish", "drop-head");

    private final AmqpAdmin admin;
    private final RabbitTemplate rabbitTemplate;
    private final ClienteGestion cliente;
    private final RabbitTopology topologia;
    private final MqAdminService monitor;
    private final String vhost;
    private final long ttlComandos;
    private final long ttlDlq;
    private final int maxLength;

    public RabbitAdminService(
            AmqpAdmin admin,
            RabbitTemplate rabbitTemplate,
            ClienteGestion cliente,
            RabbitTopology topologia,
            MqAdminService monitor,
            @Value("${spring.rabbitmq.virtual-host:/}") String vhost,
            @Value("${app.mq.command-ttl-ms:86400000}") long ttlComandos,
            @Value("${app.mq.dlq-ttl-ms:604800000}") long ttlDlq,
            @Value("${app.mq.max-length:10000}") int maxLength
    ) {
        this.admin = admin;
        this.rabbitTemplate = rabbitTemplate;
        this.cliente = cliente;
        this.topologia = topologia;
        this.monitor = monitor;
        this.vhost = vhost;
        this.ttlComandos = ttlComandos;
        this.ttlDlq = ttlDlq;
        this.maxLength = maxLength;
    }

    /** Declara la topología fija y aplica las políticas de retención por defecto (POST /api/mq-admin/topology). */
    public Map<String, Object> reconciliar() {
        List<Declarable> declaraciones = topologia.declaraciones();
        // Cada declaración pasa por enRabbit: si una cola base ya existe con otros argumentos, RabbitMQ responde 406
        // y aquí se traduce a 409 con una explicación, no a un 503 "Broker no disponible".
        int bindingsCount = 0;
        for (Declarable d : declaraciones) {
            if (d instanceof Exchange e) {
                enRabbit("el exchange", e.getName(), () -> {
                    admin.declareExchange(e);
                    return null;
                });
            }
        }
        for (Declarable d : declaraciones) {
            if (d instanceof Queue q) {
                enRabbit("la cola", q.getName(), () -> admin.declareQueue(q));
            }
        }
        for (Declarable d : declaraciones) {
            if (d instanceof Binding b) {
                bindingsCount++;
                String exchangeName = b.getExchange() != null ? b.getExchange() : "";
                enRabbit("el enlace", exchangeName, () -> {
                    admin.declareBinding(b);
                    return null;
                });
            }
        }
        monitor.aplicarRetencion(new RetentionRequest(ttlComandos, ttlDlq, maxLength));

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("exchanges", topologia.nombresExchangesProtegidos().stream().sorted().toList());
        resultado.put("queues", topologia.colasDeMonitoreo());
        resultado.put("bindings", bindingsCount);
        return resultado;
    }

    public Map<String, Object> crearCola(CrearColaRequest solicitud) {
        String nombre = solicitud.name();
        validarNombre("la cola", nombre);
        Map<String, Object> argumentos = new LinkedHashMap<>();
        if (solicitud.ttlMs() != null) {
            rango("ttlMs", solicitud.ttlMs(), 1000L, 2_592_000_000L);
            argumentos.put("x-message-ttl", solicitud.ttlMs());
        }
        if (solicitud.maxLength() != null) {
            rango("maxLength", solicitud.maxLength().longValue(), 1L, 1_000_000L);
            argumentos.put("x-max-length", solicitud.maxLength());
        }
        if (solicitud.expiresMs() != null) {
            rango("expiresMs", solicitud.expiresMs(), 1000L, 2_592_000_000L);
            argumentos.put("x-expires", solicitud.expiresMs());
        }
        if (solicitud.overflow() != null) {
            if (!OVERFLOW.contains(solicitud.overflow())) {
                throw new IllegalArgumentException("overflow debe ser reject-publish o drop-head");
            }
            argumentos.put("x-overflow", solicitud.overflow());
        }
        if (solicitud.deadLetterExchange() != null) {
            String dlx = solicitud.deadLetterExchange();
            validarNombre("el exchange dead-letter", dlx);
            // RabbitMQ acepta un DLX inexistente y los mensajes muertos se perderían en silencio: se exige que exista.
            if (!cliente.existe(RutasGestion.exchange(vhost, dlx))) {
                throw new IllegalArgumentException(
                        "El exchange dead-letter '" + dlx + "' no existe; créelo primero o quite deadLetterExchange"
                );
            }
            argumentos.put("x-dead-letter-exchange", dlx);
        }
        if (solicitud.deadLetterRoutingKey() != null) {
            String dlk = solicitud.deadLetterRoutingKey();
            validarClave(dlk);
            if (solicitud.deadLetterExchange() == null) {
                throw new IllegalArgumentException("deadLetterRoutingKey requiere deadLetterExchange");
            }
            argumentos.put("x-dead-letter-routing-key", dlk);
        }
        if (cliente.existe(RutasGestion.cola(vhost, nombre))) {
            throw new ConflictoException("La cola '" + nombre + "' ya existe");
        }
        boolean durable = Boolean.TRUE.equals(solicitud.durable());
        enRabbit("la cola", nombre, () -> admin.declareQueue(new Queue(nombre, durable, false, false, argumentos)));

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("name", nombre);
        resultado.put("durable", durable);
        resultado.put("arguments", argumentos);
        resultado.put("created", true);
        return resultado;
    }

    public Map<String, Object> eliminarCola(String nombre, boolean forzar) {
        validarNombre("la cola", nombre);
        if (!cliente.existe(RutasGestion.cola(vhost, nombre))) {
            throw new RecursoNoEncontradoException("La cola '" + nombre + "' no existe");
        }
        protegerSiEsNucleo(topologia.nombresColasProtegidas().contains(nombre), nombre, "la cola", forzar);
        enRabbit("la cola", nombre, () -> admin.deleteQueue(nombre));

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("name", nombre);
        resultado.put("deleted", true);
        return resultado;
    }

    public Map<String, Object> crearExchange(CrearExchangeRequest solicitud) {
        String nombre = solicitud.name();
        validarNombre("el exchange", nombre);
        String tipo = solicitud.type() != null ? solicitud.type() : "direct";
        if (!TIPOS_EXCHANGE.contains(tipo)) {
            throw new IllegalArgumentException(
                    "El tipo de exchange '" + tipo + "' no es válido: use direct, topic, fanout o headers"
            );
        }
        if (cliente.existe(RutasGestion.exchange(vhost, nombre))) {
            throw new ConflictoException("El exchange '" + nombre + "' ya existe");
        }
        boolean durable = Boolean.TRUE.equals(solicitud.durable());
        enRabbit("el exchange", nombre, () -> {
            admin.declareExchange(construirExchange(nombre, tipo, durable));
            return null;
        });

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("name", nombre);
        resultado.put("type", tipo);
        resultado.put("durable", durable);
        resultado.put("created", true);
        return resultado;
    }

    public Map<String, Object> eliminarExchange(String nombre, boolean forzar) {
        validarNombre("el exchange", nombre);
        if (!cliente.existe(RutasGestion.exchange(vhost, nombre))) {
            throw new RecursoNoEncontradoException("El exchange '" + nombre + "' no existe");
        }
        protegerSiEsNucleo(topologia.nombresExchangesProtegidos().contains(nombre), nombre, "el exchange", forzar);
        enRabbit("el exchange", nombre, () -> admin.deleteExchange(nombre));

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("name", nombre);
        resultado.put("deleted", true);
        return resultado;
    }

    public Map<String, Object> crearEnlace(CrearBindingRequest solicitud) {
        String origen = solicitud.source();
        if (origen == null) {
            throw new IllegalArgumentException("El exchange de origen es obligatorio");
        }
        String destino = solicitud.destination();
        if (destino == null) {
            throw new IllegalArgumentException("El destino es obligatorio");
        }
        validarNombre("el exchange de origen", origen);
        validarNombre("el destino", destino);
        validarClave(solicitud.routingKey());
        if (!TIPOS_DESTINO.contains(solicitud.destinationType())) {
            throw new IllegalArgumentException("destinationType debe ser queue o exchange");
        }
        DestinationType tipoDestino = "exchange".equals(solicitud.destinationType())
                ? DestinationType.EXCHANGE
                : DestinationType.QUEUE;
        if (!cliente.existe(RutasGestion.exchange(vhost, origen))) {
            throw new RecursoNoEncontradoException("El exchange de origen '" + origen + "' no existe");
        }
        String rutaDestino = tipoDestino == DestinationType.QUEUE
                ? RutasGestion.cola(vhost, destino)
                : RutasGestion.exchange(vhost, destino);
        if (!cliente.existe(rutaDestino)) {
            throw new RecursoNoEncontradoException(
                    "El destino '" + destino + "' (" + solicitud.destinationType() + ") no existe"
            );
        }
        if (existeEnlace(origen, destino, solicitud.destinationType(), solicitud.routingKey())) {
            throw new ConflictoException(
                    "El enlace " + origen + " -> " + destino + " con routing key '" + solicitud.routingKey() + "' ya existe"
            );
        }
        enRabbit("el enlace", origen, () -> {
            admin.declareBinding(new Binding(destino, tipoDestino, origen, solicitud.routingKey(), Map.of()));
            return null;
        });

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("source", origen);
        resultado.put("destination", destino);
        resultado.put("destinationType", solicitud.destinationType());
        resultado.put("routingKey", solicitud.routingKey());
        resultado.put("created", true);
        return resultado;
    }

    public Map<String, Object> eliminarEnlace(
            String origen,
            String destino,
            String tipoDestino,
            String clave,
            boolean forzar
    ) {
        validarNombre("el exchange de origen", origen);
        validarNombre("el destino", destino);
        validarClave(clave);
        if (!TIPOS_DESTINO.contains(tipoDestino)) {
            throw new IllegalArgumentException("destinationType debe ser queue o exchange");
        }
        if (!existeEnlace(origen, destino, tipoDestino, clave)) {
            throw new RecursoNoEncontradoException(
                    "No existe el enlace " + origen + " -> " + destino + " con routing key '" + clave + "'"
            );
        }
        protegerSiEsNucleo(topologia.esEnlaceNucleo(origen, destino), origen + " -> " + destino, "el enlace", forzar);
        DestinationType tipo = "exchange".equals(tipoDestino) ? DestinationType.EXCHANGE : DestinationType.QUEUE;
        enRabbit("el enlace", origen, () -> {
            admin.removeBinding(new Binding(destino, tipo, origen, clave, Map.of()));
            return null;
        });

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("source", origen);
        resultado.put("destination", destino);
        resultado.put("destinationType", tipoDestino);
        resultado.put("routingKey", clave);
        resultado.put("deleted", true);
        return resultado;
    }

    public Map<String, Object> publicarMensaje(String exchange, PublicarMensajeRequest solicitud) {
        validarNombre("el exchange", exchange);
        validarClave(solicitud.routingKey());
        String cuerpo = solicitud.body();
        if (cuerpo == null) {
            throw new IllegalArgumentException("El cuerpo del mensaje es obligatorio");
        }
        if (!cliente.existe(RutasGestion.exchange(vhost, exchange))) {
            throw new RecursoNoEncontradoException("El exchange '" + exchange + "' no existe");
        }
        Message mensaje = MessageBuilder.withBody(cuerpo.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setContentEncoding("utf-8")
                .setMessageId(UUID.randomUUID().toString())
                .build();
        CorrelationData correlacion = new CorrelationData(UUID.randomUUID().toString());
        try {
            rabbitTemplate.send(exchange, solicitud.routingKey(), mensaje, correlacion);
            CorrelationData.Confirm confirmacion = correlacion.getFuture().get(10, TimeUnit.SECONDS);
            if (!confirmacion.isAck()) {
                // Una confirmación negativa no es una caída del broker: es el broker rechazando el mensaje (por
                // ejemplo, cola llena con reject-publish). Se informa como conflicto y con el motivo que da el broker.
                String motivo = confirmacion.getReason() != null
                        ? ": " + confirmacion.getReason()
                        : " (cola llena con overflow reject-publish o límite alcanzado)";
                throw new ConflictoException("El mensaje fue rechazado por la política de la cola de destino" + motivo);
            }
        } catch (ConflictoException | BrokerNoDisponibleException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BrokerNoDisponibleException("No se pudo publicar en '" + exchange + "': " + ex.getMessage(), ex);
        }

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("exchange", exchange);
        resultado.put("routingKey", solicitud.routingKey());
        resultado.put("confirmed", true);
        resultado.put("routed", correlacion.getReturned() == null);
        return resultado;
    }

    public List<Map<String, Object>> exchanges() {
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (Map<?, ?> it : cliente.lista(RutasGestion.exchangesDelVhost(vhost))) {
            String nombre = it.get("name") instanceof String s ? s : "";
            if (!nombre.isEmpty() && !nombre.startsWith("amq.")) {
                Map<String, Object> fila = new LinkedHashMap<>();
                fila.put("name", it.get("name"));
                fila.put("type", it.get("type"));
                fila.put("durable", it.get("durable"));
                resultado.add(fila);
            }
        }
        return resultado;
    }

    /** Políticas vigentes del vhost (retención y límites), tal como las aplica el broker. */
    public List<Map<String, Object>> politicas() {
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (Map<?, ?> it : cliente.lista(RutasGestion.politicasDelVhost(vhost))) {
            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("name", it.get("name"));
            fila.put("pattern", it.get("pattern"));
            fila.put("applyTo", it.get("apply-to"));
            fila.put("priority", it.get("priority"));
            fila.put("definition", it.get("definition"));
            resultado.add(fila);
        }
        return resultado;
    }

    public List<Map<String, Object>> enlaces() {
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (Map<?, ?> it : cliente.lista(RutasGestion.enlacesDelVhost(vhost))) {
            String source = it.get("source") instanceof String s ? s : "";
            if (!source.isEmpty()) {
                Map<String, Object> fila = new LinkedHashMap<>();
                fila.put("source", it.get("source"));
                fila.put("destination", it.get("destination"));
                fila.put("destinationType", it.get("destination_type"));
                fila.put("routingKey", it.get("routing_key"));
                resultado.add(fila);
            }
        }
        return resultado;
    }

    private boolean existeEnlace(String origen, String destino, String tipoDestino, String clave) {
        return cliente.lista(RutasGestion.enlacesDeOrigen(vhost, origen)).stream()
                .anyMatch(it -> Objects.equals(it.get("destination"), destino)
                        && Objects.equals(it.get("destination_type"), tipoDestino)
                        && Objects.equals(it.get("routing_key"), clave));
    }

    private void protegerSiEsNucleo(boolean esNucleo, String nombre, String entidad, boolean forzar) {
        if (esNucleo && !forzar) {
            throw new ConflictoException(
                    entidad + " '" + nombre + "' forma parte de la topología protegida del clúster; "
                            + "repita la operación con force=true si realmente desea eliminarla"
            );
        }
    }

    private Exchange construirExchange(String nombre, String tipo, boolean durable) {
        return switch (tipo) {
            case "direct" -> new DirectExchange(nombre, durable, false);
            case "topic" -> new TopicExchange(nombre, durable, false);
            case "fanout" -> new FanoutExchange(nombre, durable, false);
            default -> new HeadersExchange(nombre, durable, false);
        };
    }

    /** Traduce los fallos de declaración: 406 PRECONDITION_FAILED significa que existe con otros argumentos. */
    private <T> T enRabbit(String entidad, String nombre, Supplier<T> accion) {
        try {
            return accion.get();
        } catch (Exception ex) {
            if (esPrecondicionFallida(ex)) {
                throw new ConflictoException(
                        "Ya existe " + entidad + " '" + nombre + "' con argumentos distintos (RabbitMQ 406 PRECONDITION_FAILED)"
                );
            }
            throw new BrokerNoDisponibleException(
                    "No se pudo completar la operación sobre " + entidad + " '" + nombre + "' en RabbitMQ: " + ex.getMessage(),
                    ex
            );
        }
    }

    private boolean esPrecondicionFallida(Throwable ex) {
        for (Throwable causa = ex; causa != null; causa = causa.getCause()) {
            if (causa instanceof ShutdownSignalException sse
                    && sse.getReason() instanceof AMQP.Channel.Close close
                    && close.getReplyCode() == 406) {
                return true;
            }
        }
        return false;
    }

    private void validarNombre(String entidad, String nombre) {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("El nombre de " + entidad + " es obligatorio y no puede estar vacío");
        }
        if (nombre.length() > 255) {
            throw new IllegalArgumentException("El nombre de " + entidad + " no puede superar 255 caracteres");
        }
        if (nombre.startsWith("amq.")) {
            throw new IllegalArgumentException(
                    "El prefijo 'amq.' está reservado por RabbitMQ; elija otro nombre para " + entidad
            );
        }
        if (!NOMBRE.matcher(nombre).matches()) {
            throw new IllegalArgumentException(
                    "El nombre de " + entidad + " '" + nombre
                            + "' no es válido: use letras, números, '.', '-' o '_', empezando por letra o número"
            );
        }
    }

    private void validarClave(String clave) {
        if (clave.length() > 255 || !CLAVE.matcher(clave).matches()) {
            throw new IllegalArgumentException(
                    "La routing key '" + clave
                            + "' no es válida: use letras, números, '.', '-', '_', '*' o '#' (máximo 255 caracteres)"
            );
        }
    }

    private void rango(String campo, long valor, long minimo, long maximo) {
        if (valor < minimo || valor > maximo) {
            throw new IllegalArgumentException(campo + " debe estar entre " + minimo + " y " + maximo);
        }
    }
}
