package com.rutaexpress.catalog.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Nombres centralizados de la topología RabbitMQ de catalog (prefijo app.rabbit en application.yml).
 * Los mismos valores se declaran en los demás microservicios; ninguna clase los escribe a mano.
 */
@ConfigurationProperties("app.rabbit")
public class RabbitNombres {

    private Exchanges exchanges = new Exchanges();
    private Colas queues = new Colas();
    private Enrutamiento routing = new Enrutamiento();
    private Consumidor consumer = new Consumidor();

    public RabbitNombres() {
    }

    public Exchanges getExchanges() {
        return exchanges;
    }

    public void setExchanges(Exchanges exchanges) {
        this.exchanges = exchanges;
    }

    public Colas getQueues() {
        return queues;
    }

    public void setQueues(Colas queues) {
        this.queues = queues;
    }

    public Enrutamiento getRouting() {
        return routing;
    }

    public void setRouting(Enrutamiento routing) {
        this.routing = routing;
    }

    public Consumidor getConsumer() {
        return consumer;
    }

    public void setConsumer(Consumidor consumer) {
        this.consumer = consumer;
    }

    public static class Exchanges {
        private String command = "ex.rutaexpress.cmd";
        private String events = "ex.rutaexpress.events";
        private String deadLetter = "ex.rutaexpress.dlx";

        public Exchanges() {
        }

        public String getCommand() {
            return command;
        }

        public void setCommand(String command) {
            this.command = command;
        }

        public String getEvents() {
            return events;
        }

        public void setEvents(String events) {
            this.events = events;
        }

        public String getDeadLetter() {
            return deadLetter;
        }

        public void setDeadLetter(String deadLetter) {
            this.deadLetter = deadLetter;
        }
    }

    public static class Colas {
        private Cola command = new Cola(
            "q.rutaexpress.command",
            "q.rutaexpress.command.dlq",
            "command",
            new ArrayList<>(List.of("capacity.reserve", "capacity.release"))
        );

        public Colas() {
        }

        public Cola getCommand() {
            return command;
        }

        public void setCommand(Cola command) {
            this.command = command;
        }
    }

    /** name: cola; dlq: su DLQ; deadLetterKey: clave con la que la cola envía sus rechazos al DLX; bindings: claves del direct. */
    public static class Cola {
        private String name = "";
        private String dlq = "";
        private String deadLetterKey = "";
        private List<String> bindings = new ArrayList<>();

        public Cola() {
        }

        public Cola(String name, String dlq, String deadLetterKey, List<String> bindings) {
            this.name = name;
            this.dlq = dlq;
            this.deadLetterKey = deadLetterKey;
            this.bindings = bindings;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getDlq() {
            return dlq;
        }

        public void setDlq(String dlq) {
            this.dlq = dlq;
        }

        public String getDeadLetterKey() {
            return deadLetterKey;
        }

        public void setDeadLetterKey(String deadLetterKey) {
            this.deadLetterKey = deadLetterKey;
        }

        public List<String> getBindings() {
            return bindings;
        }

        public void setBindings(List<String> bindings) {
            this.bindings = bindings;
        }
    }

    public static class Enrutamiento {
        private String capacityReserve = "capacity.reserve";
        private String capacityRelease = "capacity.release";
        private String capacityReserved = "catalog.capacity.reserved";
        private String capacityRejected = "catalog.capacity.rejected";
        private String capacityReleased = "catalog.capacity.released";

        public Enrutamiento() {
        }

        public String getCapacityReserve() {
            return capacityReserve;
        }

        public void setCapacityReserve(String capacityReserve) {
            this.capacityReserve = capacityReserve;
        }

        public String getCapacityRelease() {
            return capacityRelease;
        }

        public void setCapacityRelease(String capacityRelease) {
            this.capacityRelease = capacityRelease;
        }

        public String getCapacityReserved() {
            return capacityReserved;
        }

        public void setCapacityReserved(String capacityReserved) {
            this.capacityReserved = capacityReserved;
        }

        public String getCapacityRejected() {
            return capacityRejected;
        }

        public void setCapacityRejected(String capacityRejected) {
            this.capacityRejected = capacityRejected;
        }

        public String getCapacityReleased() {
            return capacityReleased;
        }

        public void setCapacityReleased(String capacityReleased) {
            this.capacityReleased = capacityReleased;
        }
    }

    public static class Consumidor {
        /** Mensajes no confirmados que el broker entrega a la vez (QoS). */
        private int prefetch = 10;
        /** Intentos para errores recuperables antes de enviar el mensaje a la DLQ. */
        private int maxAttempts = 3;
        /** Espera inicial del backoff exponencial entre reintentos. */
        private long initialIntervalMs = 500;

        public Consumidor() {
        }

        public int getPrefetch() {
            return prefetch;
        }

        public void setPrefetch(int prefetch) {
            this.prefetch = prefetch;
        }

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }

        public long getInitialIntervalMs() {
            return initialIntervalMs;
        }

        public void setInitialIntervalMs(long initialIntervalMs) {
            this.initialIntervalMs = initialIntervalMs;
        }
    }
}
