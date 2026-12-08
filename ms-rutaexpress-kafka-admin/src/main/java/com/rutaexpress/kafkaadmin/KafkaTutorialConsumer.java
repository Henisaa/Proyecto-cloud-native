package com.rutaexpress.kafkaadmin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Consumidor de Kafka que escucha el topic 'tutorial-particiones' con el group-id 'mi-grupo-educativo'.
 * Muestra en tiempo real:
 * - Partición: En cuál de las 3 particiones llegó el mensaje
 * - Offset: Posición secuencial dentro de esa partición
 * - Key: La clave del mensaje (null si no se envió)
 * - Mensaje: El contenido
 */
@Service
public class KafkaTutorialConsumer {

    private final Logger logger = LoggerFactory.getLogger(getClass());
    private final ConcurrentLinkedDeque<MensajeRecibido> historial = new ConcurrentLinkedDeque<>();

    public List<MensajeRecibido> ultimosMensajes() {
        return List.copyOf(historial);
    }

    @KafkaListener(
        topics = "tutorial-particiones",
        groupId = "mi-grupo-educativo"
    )
    public void listen(
        @Payload String message,
        @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
        @Header(KafkaHeaders.OFFSET) long offset,
        @Header(name = KafkaHeaders.RECEIVED_KEY, required = false) String key
    ) {
        logger.info(
            "MENSAJE RECIBIDO [tutorial-particiones] Partición: {} | Offset: {} | Key: {} | Mensaje: {}",
            partition, offset, key != null ? key : "(sin key)", message
        );

        historial.addFirst(new MensajeRecibido(partition, offset, key, message));
        while (historial.size() > 100) {
            historial.removeLast();
        }
    }
}
