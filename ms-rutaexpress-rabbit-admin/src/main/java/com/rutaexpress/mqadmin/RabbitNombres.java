package com.rutaexpress.mqadmin;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Nombres centralizados de la topología RabbitMQ de RutaExpress (prefijo app.rabbit).
 * Cada microservicio lee los mismos valores de su propio application.yml/.properties;
 * ningún productor ni consumidor declara nombres de colas o exchanges en el código.
 */
@ConfigurationProperties("app.rabbit")
public class RabbitNombres {

    private Exchanges exchanges = new Exchanges();
    private Colas queues = new Colas();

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
                List.of("capacity.reserve", "capacity.release")
        );
        private Cola notification = new Cola(
                "q.rutaexpress.notification",
                "q.rutaexpress.notification.dlq",
                "notification",
                List.of("notification.#")
        );
        private Cola audit = new Cola(
                "q.rutaexpress.audit",
                "q.rutaexpress.audit.dlq",
                "audit",
                List.of("shipment.#", "catalog.#")
        );

        public Colas() {
        }

        public Cola getCommand() {
            return command;
        }

        public void setCommand(Cola command) {
            this.command = command;
        }

        public Cola getNotification() {
            return notification;
        }

        public void setNotification(Cola notification) {
            this.notification = notification;
        }

        public Cola getAudit() {
            return audit;
        }

        public void setAudit(Cola audit) {
            this.audit = audit;
        }

        public List<Cola> todas() {
            return List.of(command, notification, audit);
        }
    }

    /** name: cola funcional; dlq: su cola de mensajes no entregados; bindings: patrones de enlace al exchange. */
    public static class Cola {
        private String name = "";
        private String dlq = "";
        private String deadLetterKey = "";
        private List<String> bindings = List.of();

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
}
