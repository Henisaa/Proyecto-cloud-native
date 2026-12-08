package com.rutaexpress.shipments.configuracion;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Nombres centralizados de la topología RabbitMQ de shipments (prefijo app.rabbit en application.yml).
 * shipments publica comandos y eventos, y consume la cola de auditoría donde llegan los resultados de catalog.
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
        private Cola audit = new Cola(
                "q.rutaexpress.audit",
                "q.rutaexpress.audit.dlq",
                "audit",
                List.of("shipment.#", "catalog.#")
        );

        public Colas() {
        }

        public Cola getAudit() {
            return audit;
        }

        public void setAudit(Cola audit) {
            this.audit = audit;
        }
    }

    /** name: cola; dlq: su DLQ; deadLetterKey: clave con la que la cola envía sus rechazos al DLX; bindings: patrones del topic. */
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
            this.bindings = new ArrayList<>(bindings);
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
            this.bindings = bindings != null ? new ArrayList<>(bindings) : new ArrayList<>();
        }
    }

    public static class Enrutamiento {
        private String capacityReserve = "capacity.reserve";
        private String capacityRelease = "capacity.release";
        private String capacityReserved = "catalog.capacity.reserved";
        private String capacityRejected = "catalog.capacity.rejected";
        private String capacityReleased = "catalog.capacity.released";
        private String capacityResultPrefix = "catalog.capacity.";
        private String shipmentStatusPrefix = "shipment.status.";
        private String notificationEmail = "notification.email.send";
        private String notificationTicket = "notification.warehouse.ticket";
        private String notificationLabel = "notification.label.generate";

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

        public String getCapacityResultPrefix() {
            return capacityResultPrefix;
        }

        public void setCapacityResultPrefix(String capacityResultPrefix) {
            this.capacityResultPrefix = capacityResultPrefix;
        }

        public String getShipmentStatusPrefix() {
            return shipmentStatusPrefix;
        }

        public void setShipmentStatusPrefix(String shipmentStatusPrefix) {
            this.shipmentStatusPrefix = shipmentStatusPrefix;
        }

        public String getNotificationEmail() {
            return notificationEmail;
        }

        public void setNotificationEmail(String notificationEmail) {
            this.notificationEmail = notificationEmail;
        }

        public String getNotificationTicket() {
            return notificationTicket;
        }

        public void setNotificationTicket(String notificationTicket) {
            this.notificationTicket = notificationTicket;
        }

        public String getNotificationLabel() {
            return notificationLabel;
        }

        public void setNotificationLabel(String notificationLabel) {
            this.notificationLabel = notificationLabel;
        }
    }

    public static class Consumidor {
        private int prefetch = 10;
        private int maxAttempts = 3;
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
