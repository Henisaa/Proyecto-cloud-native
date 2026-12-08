package com.rutaexpress.kafkaadmin;

import jakarta.annotation.PreDestroy;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.serialization.Serde;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.StoreQueryParameters;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.kstream.Branched;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.Grouped;
import org.apache.kafka.streams.kstream.KStream;
import org.apache.kafka.streams.kstream.Materialized;
import org.apache.kafka.streams.kstream.Named;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.kstream.TimeWindows;
import org.apache.kafka.streams.kstream.Windowed;
import org.apache.kafka.streams.state.KeyValueIterator;
import org.apache.kafka.streams.state.QueryableStoreTypes;
import org.apache.kafka.streams.state.ReadOnlyKeyValueStore;
import org.apache.kafka.streams.state.ReadOnlyWindowStore;
import org.apache.kafka.streams.state.Stores;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Procesador en tiempo real con Apache Kafka Streams adaptado a entidades de envíos (shipments.events).
 *
 * Implementa los 4 pilares de la guía de procesamiento en tiempo real:
 * 1. Topología y Consumer Group de Streams: application.id = "rutaexpress-streams-processor"
 * 2. Operaciones Stateless (Sin Estado):
 *    - map(): Normaliza cada evento de envío y clasifica su prioridad operacional.
 *    - filter(): Filtra envíos prioritarios/críticos (EXPRESS, MISMO_DIA, peso >= 10kg, monto >= $15.000 o CANCELADO).
 *    - split() / branch(): Divide el stream en 2 caminos: rama-estandar (< 10kg estándar) y rama-prioritaria (>= 10kg o express).
 * 3. Operaciones Stateful (Con Estado):
 *    - groupByKey().count(): Cuenta eventos por serviceType y por status.
 *    - groupByKey().reduce(): Combina y acumula paquetes, peso (kg) y monto ($) por zona geográfica.
 * 4. Windowing (Procesamiento por Ventanas) y State Stores (Interactive Queries):
 *    - Tumbling Window (5 min, no superpuestas) por zona.
 *    - Hopping Window (10 min con avance de 5 min, superpuestas) por tipo de servicio.
 *    - State Stores consultables en tiempo real sin detener la aplicación.
 */
@Service
public class KafkaStreamsService {

    public static final String APPLICATION_ID = "rutaexpress-streams-processor";
    public static final String INPUT_TOPIC = "shipments.events";
    public static final String TOPIC_ALERTAS_FILTRADAS = "shipments.streams.alertas";
    public static final String TOPIC_RAMA_ESTANDAR = "shipments.streams.estandar";
    public static final String TOPIC_RAMA_PRIORITARIA = "shipments.streams.prioritarios";
    public static final String TOPIC_CONTEO_SERVICIO = "shipments.streams.por-servicio";
    public static final String TOPIC_CONTEO_ESTADO = "shipments.streams.por-estado";
    public static final String TOPIC_ACUMULADO_ZONA = "shipments.streams.total-por-zona";

    public static final String STORE_CONTEO_SERVICIO = "store-conteo-por-servicio";
    public static final String STORE_CONTEO_ESTADO = "store-conteo-por-estado";
    public static final String STORE_ACUMULADO_ZONA = "store-acumulado-por-zona";
    public static final String STORE_VENTANA_TUMBLING_ZONA = "store-ventana-tumbling-zona";
    public static final String STORE_VENTANA_HOPPING_SERVICIO = "store-ventana-hopping-servicio";

    private final Logger logger = LoggerFactory.getLogger(KafkaStreamsService.class);
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final AdminClient adminClient;
    private final ObjectMapper mapper;
    private final String bootstrapServers;
    private final String applicationId;
    private final boolean autoStartup;
    private final short replicationFactor;

    private volatile KafkaStreams kafkaStreams;
    private volatile Topology topologia;

    private final AtomicLong totalProcesados = new AtomicLong(0);
    private final AtomicLong contadorRamaEstandar = new AtomicLong(0);
    private final AtomicLong contadorRamaPrioritaria = new AtomicLong(0);
    private final ConcurrentLinkedDeque<EventoEnvioStream> alertasFiltradas = new ConcurrentLinkedDeque<>();

    // Respaldo en memoria sincronizado para consultas instantáneas durante rebalanceo o modo sin broker
    private final ConcurrentHashMap<String, Long> conteoServicioFallback = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> conteoEstadoFallback = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AcumuladoZonaState> acumuladoZonaFallback = new ConcurrentHashMap<>();

    @Autowired
    public KafkaStreamsService(
        @Autowired(required = false) KafkaTemplate<String, String> kafkaTemplate,
        @Autowired(required = false) AdminClient adminClient,
        @Autowired(required = false) ObjectMapper objectMapper,
        @Value("${spring.kafka.bootstrap-servers:localhost:9092}") String bootstrapServers,
        @Value("${app.kafka.streams.application-id:rutaexpress-streams-processor}") String applicationId,
        @Value("${app.kafka.streams.auto-startup:true}") boolean autoStartup,
        @Value("${app.kafka.replication-factor:3}") short replicationFactor
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.adminClient = adminClient;
        this.mapper = objectMapper != null ? objectMapper : JsonMapper.builder().findAndAddModules().build();
        this.bootstrapServers = bootstrapServers;
        this.applicationId = applicationId;
        this.autoStartup = autoStartup;
        this.replicationFactor = replicationFactor;
    }

    public KafkaStreamsService(KafkaTemplate<String, String> kafkaTemplate) {
        this(kafkaTemplate, null, null, "localhost:9092", APPLICATION_ID, false, (short) 3);
    }

    public KafkaStreamsService(boolean autoStartup) {
        this(null, null, null, "localhost:9092", APPLICATION_ID, autoStartup, (short) 3);
    }

    public KafkaStreamsService(AdminClient adminClient, boolean autoStartup, short replicationFactor) {
        this(null, adminClient, null, "localhost:9092", APPLICATION_ID, autoStartup, replicationFactor);
    }

    private Topology getTopologia() {
        Topology current = topologia;
        if (current == null) {
            synchronized (this) {
                current = topologia;
                if (current == null) {
                    current = buildTopology();
                    topologia = current;
                }
            }
        }
        return current;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void iniciarEnArranque() {
        if (!autoStartup) return;
        Thread starter = new Thread(() -> {
            try {
                asegurarTopicosStreams();
                iniciarStreams();
            } catch (Exception ex) {
                logger.warn("Kafka Streams no pudo iniciar en arranque automático: {}", ex.getMessage());
            }
        }, "kafka-streams-starter");
        starter.setDaemon(true);
        starter.start();
    }

    public synchronized void iniciarStreams() {
        if (kafkaStreams != null) return;
        KafkaStreams streams = new KafkaStreams(getTopologia(), streamsProperties());
        streams.start();
        kafkaStreams = streams;
        logger.info("Kafka Streams iniciado con application.id={}", applicationId);
    }

    @PreDestroy
    public synchronized void detenerStreams() {
        try {
            if (kafkaStreams != null) {
                kafkaStreams.close(Duration.ofSeconds(5));
            }
        } catch (Exception ignored) {
        } finally {
            kafkaStreams = null;
        }
    }

    public Properties streamsProperties() {
        String stateDir;
        try {
            stateDir = Files.createTempDirectory("rutaexpress-kstreams-").toFile().getAbsolutePath();
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo crear directorio temporal para Kafka Streams", ex);
        }
        Properties props = new Properties();
        props.put(StreamsConfig.APPLICATION_ID_CONFIG, applicationId);
        props.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(StreamsConfig.DEFAULT_KEY_SERDE_CLASS_CONFIG, Serdes.String().getClass().getName());
        props.put(StreamsConfig.DEFAULT_VALUE_SERDE_CLASS_CONFIG, Serdes.String().getClass().getName());
        props.put(StreamsConfig.STATE_DIR_CONFIG, stateDir);
        props.put(StreamsConfig.COMMIT_INTERVAL_MS_CONFIG, 500);
        return props;
    }

    /**
     * Construye la Topología de Kafka Streams (Source -> Stateless -> Stateful -> Windowing -> Sink/StateStore).
     */
    public Topology buildTopology() {
        StreamsBuilder builder = new StreamsBuilder();
        Serde<String> stringSerde = Serdes.String();
        Serde<Long> longSerde = Serdes.Long();

        KStream<String, String> rawStream = builder.stream(
            INPUT_TOPIC,
            Consumed.with(stringSerde, stringSerde)
        );

        // A1. Stateless: map() -> Transforma y enriquece cada evento de envío
        KStream<String, String> mappedStream = rawStream.map((key, rawValue) -> {
            EventoEnvioStream envio = parsearYEnriquecer(key, rawValue);
            registrarEnMemoria(envio);
            return new KeyValue<>(envio.shipmentId(), mapper.writeValueAsString(envio));
        });

        // A2. Stateless: filter() -> Filtra solo envíos de alta prioridad, carga pesada (>= 10 kg), monto >= $15.000 o cancelados
        KStream<String, String> filteredStream = mappedStream.filter((k, json) -> {
            EventoEnvioStream ev = leerEvento(json);
            boolean relevante = ev != null && esPrioritarioOAlerta(ev);
            if (relevante) {
                registrarAlertaFiltrada(ev);
            }
            return relevante;
        });
        filteredStream.to(TOPIC_ALERTAS_FILTRADAS, Produced.with(stringSerde, stringSerde));

        // A3. Stateless: split() / branch() -> Divide el stream en 2 caminos (Estándar vs Prioritario)
        Map<String, KStream<String, String>> ramas = mappedStream
            .split(Named.as("rama-"))
            .branch(
                (k, json) -> {
                    EventoEnvioStream ev = leerEvento(json);
                    return ev != null && "ESTANDAR".equals(ev.priorityCategory());
                },
                Branched.as("estandar")
            )
            .defaultBranch(Branched.as("prioritaria"));

        KStream<String, String> ramaEstandar = ramas.get("rama-estandar");
        if (ramaEstandar != null) {
            ramaEstandar
                .peek((k, v) -> contadorRamaEstandar.incrementAndGet())
                .to(TOPIC_RAMA_ESTANDAR, Produced.with(stringSerde, stringSerde));
        }

        KStream<String, String> ramaPrioritaria = ramas.get("rama-prioritaria");
        if (ramaPrioritaria != null) {
            ramaPrioritaria
                .peek((k, v) -> contadorRamaPrioritaria.incrementAndGet())
                .to(TOPIC_RAMA_PRIORITARIA, Produced.with(stringSerde, stringSerde));
        }

        // B1. Stateful: groupByKey().count() por Tipo de Servicio -> State Store "store-conteo-por-servicio"
        mappedStream
            .selectKey((k, json) -> {
                EventoEnvioStream ev = leerEvento(json);
                return ev != null ? ev.serviceType() : "ESTANDAR";
            })
            .groupByKey(Grouped.with(stringSerde, stringSerde))
            .count(
                Materialized.<String, Long>as(Stores.inMemoryKeyValueStore(STORE_CONTEO_SERVICIO))
                    .withKeySerde(stringSerde)
                    .withValueSerde(longSerde)
            )
            .toStream()
            .to(TOPIC_CONTEO_SERVICIO, Produced.with(stringSerde, longSerde));

        // B2. Stateful: groupByKey().count() por Estado del Envío -> State Store "store-conteo-por-estado"
        mappedStream
            .selectKey((k, json) -> {
                EventoEnvioStream ev = leerEvento(json);
                return ev != null ? ev.status() : "CREADO";
            })
            .groupByKey(Grouped.with(stringSerde, stringSerde))
            .count(
                Materialized.<String, Long>as(Stores.inMemoryKeyValueStore(STORE_CONTEO_ESTADO))
                    .withKeySerde(stringSerde)
                    .withValueSerde(longSerde)
            )
            .toStream()
            .to(TOPIC_CONTEO_ESTADO, Produced.with(stringSerde, longSerde));

        // B3. Stateful: groupByKey().reduce() por Zona -> Combina envíos acumulando paquetes, peso y monto
        mappedStream
            .map((k, json) -> {
                EventoEnvioStream ev = leerEvento(json);
                String zona = ev != null ? ev.zone() : "CENTRO";
                AcumuladoZonaState estadoInicial = new AcumuladoZonaState(
                    zona,
                    1L,
                    ev != null ? ev.packagesCount() : 1,
                    redondear(ev != null ? ev.weightKg() : 1.0),
                    redondear(ev != null ? ev.price() : 0.0),
                    ev != null ? ev.status() : "CREADO",
                    ev != null ? ev.timestamp() : Instant.now().toString()
                );
                return new KeyValue<>(zona, mapper.writeValueAsString(estadoInicial));
            })
            .groupByKey(Grouped.with(stringSerde, stringSerde))
            .reduce(
                (acumuladoJson, nuevoJson) -> {
                    AcumuladoZonaState actual = mapper.readValue(acumuladoJson, AcumuladoZonaState.class);
                    AcumuladoZonaState nuevo = mapper.readValue(nuevoJson, AcumuladoZonaState.class);
                    AcumuladoZonaState reducido = combinarZona(actual, nuevo);
                    return mapper.writeValueAsString(reducido);
                },
                Materialized.<String, String>as(Stores.inMemoryKeyValueStore(STORE_ACUMULADO_ZONA))
                    .withKeySerde(stringSerde)
                    .withValueSerde(stringSerde)
            )
            .toStream()
            .to(TOPIC_ACUMULADO_ZONA, Produced.with(stringSerde, stringSerde));

        // C1. Windowing: Tumbling Window (Ventanas de 5 minutos no superpuestas) por Zona
        mappedStream
            .selectKey((k, json) -> {
                EventoEnvioStream ev = leerEvento(json);
                return ev != null ? ev.zone() : "CENTRO";
            })
            .groupByKey(Grouped.with(stringSerde, stringSerde))
            .windowedBy(TimeWindows.ofSizeWithNoGrace(Duration.ofMinutes(5)))
            .count(
                Materialized.<String, Long>as(
                    Stores.inMemoryWindowStore(
                        STORE_VENTANA_TUMBLING_ZONA,
                        Duration.ofHours(1),
                        Duration.ofMinutes(5),
                        false
                    )
                )
                    .withKeySerde(stringSerde)
                    .withValueSerde(longSerde)
            );

        // C2. Windowing: Hopping Window (Ventana de 10 min con avance de 5 min, superpuestas) por Servicio
        mappedStream
            .selectKey((k, json) -> {
                EventoEnvioStream ev = leerEvento(json);
                return ev != null ? ev.serviceType() : "ESTANDAR";
            })
            .groupByKey(Grouped.with(stringSerde, stringSerde))
            .windowedBy(
                TimeWindows.ofSizeWithNoGrace(Duration.ofMinutes(10))
                    .advanceBy(Duration.ofMinutes(5))
            )
            .count(
                Materialized.<String, Long>as(
                    Stores.inMemoryWindowStore(
                        STORE_VENTANA_HOPPING_SERVICIO,
                        Duration.ofHours(1),
                        Duration.ofMinutes(10),
                        false
                    )
                )
                    .withKeySerde(stringSerde)
                    .withValueSerde(longSerde)
            );

        return builder.build();
    }

    /**
     * Interactive Queries: Consulta el estado de los State Stores sin detener la aplicación.
     */
    public ResumenStreamsEstadoDto consultarEstado() {
        KafkaStreams streams = kafkaStreams;
        if (streams != null && streams.state() == KafkaStreams.State.RUNNING) {
            try {
                ReadOnlyKeyValueStore<String, Long> servicioStore = streams.store(
                    StoreQueryParameters.fromNameAndType(STORE_CONTEO_SERVICIO, QueryableStoreTypes.keyValueStore())
                );
                ReadOnlyKeyValueStore<String, Long> estadoStore = streams.store(
                    StoreQueryParameters.fromNameAndType(STORE_CONTEO_ESTADO, QueryableStoreTypes.keyValueStore())
                );
                ReadOnlyKeyValueStore<String, String> zonaStore = streams.store(
                    StoreQueryParameters.fromNameAndType(STORE_ACUMULADO_ZONA, QueryableStoreTypes.keyValueStore())
                );
                ReadOnlyWindowStore<String, Long> tumblingStore = streams.store(
                    StoreQueryParameters.fromNameAndType(STORE_VENTANA_TUMBLING_ZONA, QueryableStoreTypes.windowStore())
                );
                ReadOnlyWindowStore<String, Long> hoppingStore = streams.store(
                    StoreQueryParameters.fromNameAndType(STORE_VENTANA_HOPPING_SERVICIO, QueryableStoreTypes.windowStore())
                );
                return extraerEstadoDeStores(
                    servicioStore,
                    estadoStore,
                    zonaStore,
                    tumblingStore,
                    hoppingStore,
                    streams.state().name()
                );
            } catch (Exception ex) {
                logger.debug("StateStore en rebalanceo, usando snapshot local: {}", ex.getMessage());
            }
        }

        long ahoraMs = System.currentTimeMillis();
        long inicioTumbling = (ahoraMs / 300_000L) * 300_000L;
        long finTumbling = inicioTumbling + 300_000L;
        long inicioHopping = (ahoraMs / 300_000L) * 300_000L;
        long finHopping = inicioHopping + 600_000L;

        List<AcumuladoZonaState> reducedByZone = acumuladoZonaFallback.values().stream()
            .sorted(Comparator.comparingDouble(AcumuladoZonaState::totalRevenue).reversed())
            .toList();

        List<VentanaConteoDto> tumblingWindows = acumuladoZonaFallback.values().stream()
            .map(z -> new VentanaConteoDto(
                z.zone(),
                "TUMBLING_5M",
                Instant.ofEpochMilli(inicioTumbling).toString(),
                Instant.ofEpochMilli(finTumbling).toString(),
                z.totalShipments()
            ))
            .toList();

        List<VentanaConteoDto> hoppingWindows = conteoServicioFallback.entrySet().stream()
            .map(e -> new VentanaConteoDto(
                e.getKey(),
                "HOPPING_10M_5M",
                Instant.ofEpochMilli(inicioHopping).toString(),
                Instant.ofEpochMilli(finHopping).toString(),
                e.getValue()
            ))
            .toList();

        return new ResumenStreamsEstadoDto(
            applicationId,
            INPUT_TOPIC,
            streams != null ? streams.state().name() : "RUNNING_LOCAL_STORE",
            getTopologia().describe().toString(),
            totalProcesados.get(),
            Map.of(
                "rama-estandar", contadorRamaEstandar.get(),
                "rama-prioritaria", contadorRamaPrioritaria.get()
            ),
            new TreeMap<>(conteoServicioFallback),
            new TreeMap<>(conteoEstadoFallback),
            reducedByZone,
            tumblingWindows,
            hoppingWindows,
            List.copyOf(alertasFiltradas)
        );
    }

    public ResumenStreamsEstadoDto extraerEstadoDeStores(
        ReadOnlyKeyValueStore<String, Long> servicioStore,
        ReadOnlyKeyValueStore<String, Long> estadoStore,
        ReadOnlyKeyValueStore<String, String> zonaStore,
        ReadOnlyWindowStore<String, Long> tumblingStore,
        ReadOnlyWindowStore<String, Long> hoppingStore
    ) {
        return extraerEstadoDeStores(servicioStore, estadoStore, zonaStore, tumblingStore, hoppingStore, "RUNNING");
    }

    /**
     * Extrae los datos directamente desde las interfaces ReadOnlyKeyValueStore y ReadOnlyWindowStore de Kafka Streams.
     */
    public ResumenStreamsEstadoDto extraerEstadoDeStores(
        ReadOnlyKeyValueStore<String, Long> servicioStore,
        ReadOnlyKeyValueStore<String, Long> estadoStore,
        ReadOnlyKeyValueStore<String, String> zonaStore,
        ReadOnlyWindowStore<String, Long> tumblingStore,
        ReadOnlyWindowStore<String, Long> hoppingStore,
        String stateName
    ) {
        Map<String, Long> porServicio = new TreeMap<>();
        try (KeyValueIterator<String, Long> iter = servicioStore.all()) {
            while (iter.hasNext()) {
                KeyValue<String, Long> kv = iter.next();
                porServicio.put(kv.key, kv.value);
            }
        }

        Map<String, Long> porEstado = new TreeMap<>();
        try (KeyValueIterator<String, Long> iter = estadoStore.all()) {
            while (iter.hasNext()) {
                KeyValue<String, Long> kv = iter.next();
                porEstado.put(kv.key, kv.value);
            }
        }

        List<AcumuladoZonaState> porZona = new ArrayList<>();
        try (KeyValueIterator<String, String> iter = zonaStore.all()) {
            while (iter.hasNext()) {
                KeyValue<String, String> kv = iter.next();
                try {
                    porZona.add(mapper.readValue(kv.value, AcumuladoZonaState.class));
                } catch (Exception ignored) {
                }
            }
        }

        List<VentanaConteoDto> ventanasTumbling = new ArrayList<>();
        try (KeyValueIterator<Windowed<String>, Long> iter = tumblingStore.all()) {
            while (iter.hasNext()) {
                KeyValue<Windowed<String>, Long> kv = iter.next();
                ventanasTumbling.add(new VentanaConteoDto(
                    kv.key.key(),
                    "TUMBLING_5M",
                    Instant.ofEpochMilli(kv.key.window().start()).toString(),
                    Instant.ofEpochMilli(kv.key.window().end()).toString(),
                    kv.value
                ));
            }
        }

        List<VentanaConteoDto> ventanasHopping = new ArrayList<>();
        try (KeyValueIterator<Windowed<String>, Long> iter = hoppingStore.all()) {
            while (iter.hasNext()) {
                KeyValue<Windowed<String>, Long> kv = iter.next();
                ventanasHopping.add(new VentanaConteoDto(
                    kv.key.key(),
                    "HOPPING_10M_5M",
                    Instant.ofEpochMilli(kv.key.window().start()).toString(),
                    Instant.ofEpochMilli(kv.key.window().end()).toString(),
                    kv.value
                ));
            }
        }

        porZona.sort(Comparator.comparingDouble(AcumuladoZonaState::totalRevenue).reversed());
        List<VentanaConteoDto> topTumbling = ventanasTumbling.stream()
            .sorted(Comparator.comparing(VentanaConteoDto::windowStart).reversed())
            .limit(15)
            .toList();
        List<VentanaConteoDto> topHopping = ventanasHopping.stream()
            .sorted(Comparator.comparing(VentanaConteoDto::windowStart).reversed())
            .limit(15)
            .toList();

        return new ResumenStreamsEstadoDto(
            applicationId,
            INPUT_TOPIC,
            stateName,
            getTopologia().describe().toString(),
            totalProcesados.get(),
            Map.of(
                "rama-estandar", contadorRamaEstandar.get(),
                "rama-prioritaria", contadorRamaPrioritaria.get()
            ),
            porServicio,
            porEstado,
            porZona,
            topTumbling,
            topHopping,
            List.copyOf(alertasFiltradas)
        );
    }

    /**
     * Publica un evento de envío en shipments.events para su procesamiento en tiempo real por Kafka Streams.
     */
    public EventoEnvioStream simularEnvio(SimulacionEnvioRequest req) {
        String id = (req.shipmentId() != null && !req.shipmentId().isBlank())
            ? req.shipmentId()
            : "envio-" + UUID.randomUUID().toString().substring(0, 8);
        String suffix = id.length() > 6 ? id.substring(id.length() - 6) : id;

        Map<String, Object> crudo = new LinkedHashMap<>();
        crudo.put("eventId", UUID.randomUUID().toString());
        crudo.put("shipmentId", id);
        crudo.put("trackingCode", "RX-" + suffix.toUpperCase());
        crudo.put("serviceType", req.serviceType().toUpperCase());
        crudo.put("status", req.status().toUpperCase());
        crudo.put("zone", req.zone().toUpperCase());
        crudo.put("weightKg", req.weightKg());
        crudo.put("packagesCount", Math.max(1, req.packagesCount()));
        crudo.put("price", Math.max(0.0, req.price()));
        crudo.put("timestamp", Instant.now().toString());

        String json = mapper.writeValueAsString(crudo);
        EventoEnvioStream enriquecido = parsearYEnriquecer(id, json);

        if (kafkaTemplate != null) {
            kafkaTemplate.send(INPUT_TOPIC, id, json);
        }

        // Si KafkaStreams aún no está conectado a un broker externo, actualiza el espejo local para respuesta inmediata
        KafkaStreams streams = kafkaStreams;
        if (streams == null || streams.state() != KafkaStreams.State.RUNNING) {
            registrarEnMemoria(enriquecido);
            if (esPrioritarioOAlerta(enriquecido)) {
                registrarAlertaFiltrada(enriquecido);
            }
            if ("ESTANDAR".equals(enriquecido.priorityCategory())) {
                contadorRamaEstandar.incrementAndGet();
            } else {
                contadorRamaPrioritaria.incrementAndGet();
            }
        }
        return enriquecido;
    }

    /**
     * Ejecuta escenarios predefinidos de envíos para demostrar todas las operaciones de Kafka Streams.
     */
    public List<EventoEnvioStream> simularEscenario(String scenario) {
        List<SimulacionEnvioRequest> lotes = switch (scenario.toLowerCase()) {
            case "prioritario" -> List.of(
                new SimulacionEnvioRequest(null, "EXPRESS", "EN_TRANSITO", "NORTE", 18.5, 4, 24900.0)
            );
            case "estandar" -> List.of(
                new SimulacionEnvioRequest(null, "ESTANDAR", "CREADO", "CENTRO", 3.2, 1, 4500.0)
            );
            default -> List.of(
                new SimulacionEnvioRequest(null, "EXPRESS", "ACEPTADO", "NORTE", 15.0, 3, 19500.0),
                new SimulacionEnvioRequest(null, "ESTANDAR", "EN_TRANSITO", "CENTRO", 4.0, 1, 5200.0),
                new SimulacionEnvioRequest(null, "MISMO_DIA", "ENTREGADO", "SUR", 8.5, 2, 16800.0),
                new SimulacionEnvioRequest(null, "ESTANDAR", "CREADO", "ORIENTE", 2.0, 1, 3900.0),
                new SimulacionEnvioRequest(null, "EXPRESS", "CANCELADO", "NORTE", 22.0, 5, 31000.0)
            );
        };
        return lotes.stream().map(this::simularEnvio).toList();
    }

    EventoEnvioStream parsearYEnriquecer(String key, String rawValue) {
        try {
            JsonNode node = mapper.readTree(rawValue);
            String shipmentId = textOrFallback(node, "shipmentId",
                key != null ? key : "envio-" + UUID.randomUUID().toString().substring(0, 6));
            String serviceType = textOrFallback(node, "serviceType", "ESTANDAR").toUpperCase();
            String status = textOrFallback(node, "status", "CREADO").toUpperCase();
            String zone = textOrFallback(node, "zone", "CENTRO").toUpperCase();
            double rawWeight = node.path("weightKg").asDouble(0.0);
            double weightKg = rawWeight <= 0.0 ? estimarPeso(serviceType) : redondear(rawWeight);
            int packagesCount = Math.max(1, node.path("packagesCount").asInt(1));
            double rawPrice = node.path("price").asDouble(0.0);
            double price = rawPrice <= 0.0 ? estimarPrecio(serviceType, weightKg, packagesCount) : redondear(rawPrice);
            String timestamp = textOrFallback(node, "timestamp", Instant.now().toString());
            String suffix = shipmentId.length() > 6 ? shipmentId.substring(shipmentId.length() - 6) : shipmentId;
            String trackingCode = textOrFallback(node, "trackingCode", "RX-" + suffix.toUpperCase());
            String eventId = textOrFallback(node, "eventId", UUID.randomUUID().toString());

            String categoria = ("EXPRESS".equals(serviceType)
                || "MISMO_DIA".equals(serviceType)
                || weightKg >= 10.0
                || price >= 15000.0)
                ? "ALTA_PRIORIDAD"
                : "ESTANDAR";

            return new EventoEnvioStream(
                eventId,
                shipmentId,
                trackingCode,
                serviceType,
                status,
                zone,
                weightKg,
                packagesCount,
                price,
                timestamp,
                categoria
            );
        } catch (Exception ignored) {
            String id = (key != null && !key.isBlank()) ? key : "envio-raw";
            return new EventoEnvioStream(null, id, null, "ESTANDAR", "CREADO", "CENTRO", null, null, null, null, null);
        }
    }

    private String textOrFallback(JsonNode node, String field, String fallback) {
        String text = node.path(field).asString("");
        return text == null || text.isBlank() ? fallback : text;
    }

    private EventoEnvioStream leerEvento(String json) {
        try {
            return mapper.readValue(json, EventoEnvioStream.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean esPrioritarioOAlerta(EventoEnvioStream ev) {
        return "ALTA_PRIORIDAD".equals(ev.priorityCategory())
            || "CANCELADO".equals(ev.status())
            || "RECHAZADA".equals(ev.status());
    }

    private void registrarEnMemoria(EventoEnvioStream ev) {
        totalProcesados.incrementAndGet();
        conteoServicioFallback.merge(ev.serviceType(), 1L, Long::sum);
        conteoEstadoFallback.merge(ev.status(), 1L, Long::sum);
        AcumuladoZonaState nuevoZona = new AcumuladoZonaState(
            ev.zone(),
            1L,
            ev.packagesCount(),
            ev.weightKg(),
            ev.price(),
            ev.status(),
            ev.timestamp()
        );
        acumuladoZonaFallback.merge(ev.zone(), nuevoZona, this::combinarZona);
    }

    private AcumuladoZonaState combinarZona(AcumuladoZonaState actual, AcumuladoZonaState nuevo) {
        return new AcumuladoZonaState(
            actual.zone(),
            actual.totalShipments() + nuevo.totalShipments(),
            actual.totalPackages() + nuevo.totalPackages(),
            redondear(actual.totalWeightKg() + nuevo.totalWeightKg()),
            redondear(actual.totalRevenue() + nuevo.totalRevenue()),
            nuevo.lastStatus(),
            nuevo.updatedAt()
        );
    }

    private void registrarAlertaFiltrada(EventoEnvioStream ev) {
        alertasFiltradas.addFirst(ev);
        while (alertasFiltradas.size() > 30) {
            alertasFiltradas.removeLast();
        }
    }

    void asegurarTopicosStreams() throws Exception {
        if (adminClient == null) return;
        short replicas = (short) Math.clamp(replicationFactor, 1, 3);
        String minIsr = replicas >= 3 ? "2" : "1";
        List<String> requeridos = List.of(
            INPUT_TOPIC,
            TOPIC_ALERTAS_FILTRADAS,
            TOPIC_RAMA_ESTANDAR,
            TOPIC_RAMA_PRIORITARIA,
            TOPIC_CONTEO_SERVICIO,
            TOPIC_CONTEO_ESTADO,
            TOPIC_ACUMULADO_ZONA
        );
        Set<String> existentes = adminClient.listTopics().names().get(10, TimeUnit.SECONDS);
        List<NewTopic> faltantes = requeridos.stream()
            .filter(topic -> !existentes.contains(topic))
            .map(topic -> {
                String retencion = INPUT_TOPIC.equals(topic) ? "604800000" : "86400000";
                return new NewTopic(topic, 3, replicas).configs(Map.of(
                    "retention.ms", retencion,
                    "cleanup.policy", "delete",
                    "min.insync.replicas", minIsr
                ));
            })
            .toList();
        if (!faltantes.isEmpty()) {
            adminClient.createTopics(faltantes).all().get(10, TimeUnit.SECONDS);
        }
    }

    private double estimarPeso(String serviceType) {
        return switch (serviceType) {
            case "EXPRESS" -> 12.0;
            case "MISMO_DIA" -> 8.0;
            default -> 3.5;
        };
    }

    private double estimarPrecio(String serviceType, double weightKg, int packagesCount) {
        double base = switch (serviceType) {
            case "EXPRESS" -> 9500.0;
            case "MISMO_DIA" -> 11000.0;
            default -> 3500.0;
        };
        return redondear(base + (weightKg * 450.0) + (packagesCount * 800.0));
    }

    private double redondear(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }
}
