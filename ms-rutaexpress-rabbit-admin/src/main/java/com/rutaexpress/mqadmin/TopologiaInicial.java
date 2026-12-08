package com.rutaexpress.mqadmin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Al terminar de arrancar aplica la topología fija y las políticas de retención, de forma idempotente (P0-07).
 * Si RabbitMQ aún no responde se reintenta en un hilo aparte, sin retrasar el arranque ni el healthcheck.
 * En un clúster nuevo, Policies muestra rutaexpress.trabajo y rutaexpress.dlq sin llamar a ningún endpoint.
 */
@Component
public class TopologiaInicial {

    private static final Logger log = LoggerFactory.getLogger(TopologiaInicial.class);

    private final RabbitAdminService admin;
    private final boolean habilitado;
    private final int intentos;
    private final long esperaMs;

    public TopologiaInicial(
            RabbitAdminService admin,
            @Value("${app.mq.apply-on-startup:true}") boolean habilitado,
            @Value("${app.mq.startup-retries:20}") int intentos,
            @Value("${app.mq.startup-retry-delay-ms:15000}") long esperaMs
    ) {
        this.admin = admin;
        this.habilitado = habilitado;
        this.intentos = intentos;
        this.esperaMs = esperaMs;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void alArrancar() {
        if (!habilitado) {
            return;
        }
        Thread hilo = new Thread(this::aplicarConReintentos, "topologia-inicial");
        hilo.setDaemon(true);
        hilo.start();
    }

    public void aplicarConReintentos() {
        for (int intento = 1; intento <= intentos; intento++) {
            try {
                admin.reconciliar();
                log.info("Topología y políticas de retención aplicadas (intento {})", intento);
                return;
            } catch (ConflictoException ex) {
                // Una cola base existe con otros argumentos: reintentar no lo arregla; se deja para el operador.
                log.error("No se pudo aplicar la topología inicial: {}", ex.getMessage());
                return;
            } catch (RuntimeException ex) {
                log.warn(
                        "RabbitMQ aún no está listo para la topología inicial (intento {} de {}): {}",
                        intento,
                        intentos,
                        ex.getMessage()
                );
                try {
                    Thread.sleep(esperaMs);
                } catch (InterruptedException interrumpido) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        log.error("La topología inicial no se pudo aplicar tras {} intentos; use POST /api/mq-admin/topology", intentos);
    }
}
