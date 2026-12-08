package com.rutaexpress.kafkaadmin;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

/**
 * Controlador REST que envía mensajes a Kafka según la guía tutorial de tópicos, particiones,
 * offsets y procesamiento en tiempo real con Kafka Streams.
 *
 * Demuestra:
 * - Sin Key: Round Robin (distribuye entre particiones 0, 1, 2...)
 * - Con Key: Sticky Partitioning (todos a la misma partición según hash de la clave)
 * - Kafka Streams sobre shipments.events: Stateless (map, filter, branch), Stateful (count, reduce),
 *   Windowing (Tumbling 5m y Hopping 10m/5m) e Interactive Queries sobre State Stores.
 */
@RestController
@RequestMapping("/api/kafka")
public class KafkaController {

    private static final String TOPIC_NAME = "tutorial-particiones";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTutorialConsumer consumer;
    private final KafkaStreamsService streamsService;
    private final KafkaErrorHandlingService errorHandlingService;
    private final KafkaAdminService adminService;

    public KafkaController(
        KafkaTemplate<String, String> kafkaTemplate,
        KafkaTutorialConsumer consumer,
        @Autowired(required = false) KafkaStreamsService streamsService,
        @Autowired(required = false) KafkaErrorHandlingService errorHandlingService,
        @Autowired(required = false) KafkaAdminService adminService
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.consumer = consumer;
        this.streamsService = streamsService;
        this.errorHandlingService = errorHandlingService;
        this.adminService = adminService;
    }

    private void ensureTutorialTopic() {
        if (adminService != null) {
            try {
                adminService.reconcile();
            } catch (Exception ignored) {
            }
        }
    }

    @GetMapping("/send")
    public String sendMessageGet(
        @RequestParam String message,
        @RequestParam(required = false) String key
    ) {
        ensureTutorialTopic();
        if (key != null && !key.isEmpty()) {
            // Con Key: Kafka calcula hash(key) para determinar partición
            // Todos los mensajes con la misma key van a la MISMA partición
            kafkaTemplate.send(TOPIC_NAME, key, message);
            return "Mensaje enviado al topic '" + TOPIC_NAME + "' con KEY: " + key + " | MENSAJE: " + message;
        } else {
            // Sin Key: Kafka usa Round Robin
            // Distribuye automáticamente entre particiones 0, 1, 2
            kafkaTemplate.send(TOPIC_NAME, message);
            return "Mensaje enviado al topic '" + TOPIC_NAME + "' (sin key - distribución automática) | MENSAJE: " + message;
        }
    }

    @PostMapping("/send")
    public String sendMessagePost(
        @RequestParam String message,
        @RequestParam(required = false) String key
    ) {
        ensureTutorialTopic();
        if (key != null && !key.isEmpty()) {
            kafkaTemplate.send(TOPIC_NAME, key, message);
        } else {
            kafkaTemplate.send(TOPIC_NAME, message);
        }
        return "Mensaje enviado: " + message + " Key: " + key;
    }

    @GetMapping("/health")
    public String health() {
        return "Aplicación de Kafka Tutorial está corriendo en puerto 8888";
    }

    @GetMapping("/messages")
    public List<MensajeRecibido> messages() {
        return consumer.ultimosMensajes();
    }

    @GetMapping("/streams/state")
    public ResumenStreamsEstadoDto streamsState() {
        KafkaStreamsService processor = streamsService != null ? streamsService : new KafkaStreamsService(kafkaTemplate);
        return processor.consultarEstado();
    }

    @PostMapping("/streams/simulate")
    public Map<String, Object> simulateStreamsPost(
        @RequestParam(required = false) String scenario,
        @RequestBody(required = false) SimulacionEnvioRequest body
    ) {
        KafkaStreamsService processor = streamsService != null ? streamsService : new KafkaStreamsService(kafkaTemplate);
        List<EventoEnvioStream> procesados = (scenario != null && !scenario.isBlank())
            ? processor.simularEscenario(scenario)
            : List.of(processor.simularEnvio(body != null ? body : new SimulacionEnvioRequest()));
        return Map.of(
            "success", true,
            "processedCount", procesados.size(),
            "events", procesados,
            "state", processor.consultarEstado()
        );
    }

    @GetMapping("/streams/simulate")
    public Map<String, Object> simulateStreamsGet(
        @RequestParam(defaultValue = "rafaga") String scenario
    ) {
        KafkaStreamsService processor = streamsService != null ? streamsService : new KafkaStreamsService(kafkaTemplate);
        List<EventoEnvioStream> procesados = processor.simularEscenario(scenario);
        return Map.of(
            "success", true,
            "processedCount", procesados.size(),
            "events", procesados,
            "state", processor.consultarEstado()
        );
    }

    @PostMapping("/tuning/init")
    public Map<String, Object> initTuningTopics() throws ExecutionException, InterruptedException, TimeoutException {
        List<String> topics = adminService != null ? adminService.reconcileTuningAndErrorTopics() : List.of();
        return Map.of("success", true, "topics", topics);
    }

    @GetMapping("/errors/state")
    public ErrorHandlingStateDto errorHandlingState() {
        KafkaErrorHandlingService svc = errorHandlingService != null ? errorHandlingService : new KafkaErrorHandlingService(kafkaTemplate);
        return svc.estado();
    }

    @PostMapping("/errors/simulate")
    public Map<String, Object> simulateErrorScenario(
        @RequestParam(required = false) String scenario,
        @RequestBody(required = false) SimulacionErrorRequest body
    ) {
        KafkaErrorHandlingService svc = errorHandlingService != null ? errorHandlingService : new KafkaErrorHandlingService(kafkaTemplate);
        SimulacionErrorRequest base = body != null ? body : new SimulacionErrorRequest();
        SimulacionErrorRequest request = (scenario != null && !scenario.isBlank()) ? base.withScenario(scenario) : base;
        return svc.simularEscenario(request);
    }

    @GetMapping("/dlt")
    public List<DeadLetterMensajeDto> listDlt() {
        KafkaErrorHandlingService svc = errorHandlingService != null ? errorHandlingService : new KafkaErrorHandlingService(kafkaTemplate);
        return svc.listarDlt();
    }

    @PostMapping("/dlt/reprocess")
    public Map<String, Object> reprocessDlt(@RequestParam(required = false) String dltId) {
        KafkaErrorHandlingService svc = errorHandlingService != null ? errorHandlingService : new KafkaErrorHandlingService(kafkaTemplate);
        return svc.reprocesarDlt(dltId);
    }
}
