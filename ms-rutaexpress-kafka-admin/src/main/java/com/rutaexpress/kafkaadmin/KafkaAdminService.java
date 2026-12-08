package com.rutaexpress.kafkaadmin;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ConsumerGroupListing;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.MemberDescription;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.ConfigResource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class KafkaAdminService {

    private static final Set<String> CORE_TOPICS = Set.of(
        "shipments.events",
        "audit.timeline",
        "catalog.events",
        "tutorial-particiones",
        "sensor-topic",
        "ordenes-creadas"
    );

    private static final Set<String> STREAMS_TOPICS = Set.of(
        "shipments.streams.alertas",
        "shipments.streams.estandar",
        "shipments.streams.prioritarios",
        "shipments.streams.por-servicio",
        "shipments.streams.por-estado",
        "shipments.streams.total-por-zona"
    );

    private static final Set<String> PROTECTED_TOPICS;

    static {
        Set<String> set = new HashSet<>();
        set.addAll(CORE_TOPICS);
        set.addAll(STREAMS_TOPICS);
        set.addAll(Set.of(
            "shipments.events.report.DLT",
            "shipments.events.audit.DLT",
            "audit.timeline.audit.DLT",
            "catalog.events.audit.DLT",
            "ordenes-creadas.DLT"
        ));
        PROTECTED_TOPICS = Set.copyOf(set);
    }

    private static final Set<String> PROTECTED_GROUPS = Set.of(
        "ms-rutaexpress-audit-group",
        "ms-rutaexpress-report-group",
        "rutaexpress-streams-processor"
    );

    private static final Set<String> ALLOWED_TOPIC_CONFIGS = Set.of(
        "retention.ms",
        "retention.bytes",
        "cleanup.policy",
        "min.insync.replicas",
        "segment.ms",
        "max.message.bytes",
        "compression.type"
    );

    private static final Pattern CUSTOM_TOPIC_PATTERN = Pattern.compile("rutaexpress[.][a-zA-Z0-9._-]+");
    private static final Pattern DLT_TOPIC_PATTERN = Pattern.compile(
        "(shipments[.]events|audit[.]timeline|catalog[.]events|tutorial-particiones|sensor-topic|ordenes-creadas)([.][a-zA-Z0-9._-]+)?[.]DLT"
    );
    private static final Pattern MANAGED_GROUP_PATTERN = Pattern.compile(
        "ms-rutaexpress-(audit|report)-group|mi-grupo-educativo|rutaexpress-streams-processor|analytics-group|error-handling-group|dlt-audit-group|rutaexpress[.][a-zA-Z0-9._-]+-group"
    );

    private final AdminClient admin;
    private final short replicas;
    private final long timeout;

    public KafkaAdminService(
        AdminClient admin,
        @Value("${app.kafka.replication-factor:3}") short replicas,
        @Value("${app.kafka.timeout-seconds:10}") long timeout
    ) {
        this.admin = admin;
        this.replicas = replicas;
        this.timeout = timeout;
    }

    public Map<String, Object> cluster() throws ExecutionException, InterruptedException, TimeoutException {
        var cluster = admin.describeCluster();
        String clusterId = cluster.clusterId().get(timeout, TimeUnit.SECONDS);
        List<Map<String, Object>> nodes = cluster.nodes().get(timeout, TimeUnit.SECONDS).stream()
            .map(n -> Map.<String, Object>of("id", n.id(), "host", n.host(), "port", n.port()))
            .toList();
        return Map.of("clusterId", clusterId, "nodes", nodes);
    }

    public List<String> topics() throws ExecutionException, InterruptedException, TimeoutException {
        return admin.listTopics().names().get(timeout, TimeUnit.SECONDS).stream()
            .filter(this::managed)
            .sorted()
            .toList();
    }

    public Map<String, Object> describe(String name) throws ExecutionException, InterruptedException, TimeoutException {
        requireManaged(name);
        TopicDescription topic = admin.describeTopics(List.of(name)).allTopicNames().get(timeout, TimeUnit.SECONDS).get(name);
        if (topic == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tópico '" + name + "' no encontrado");
        }
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
        Config config = admin.describeConfigs(List.of(resource)).all().get(timeout, TimeUnit.SECONDS).get(resource);
        Map<String, String> entries = new LinkedHashMap<>();
        if (config != null && config.entries() != null) {
            for (ConfigEntry entry : config.entries()) {
                if (ALLOWED_TOPIC_CONFIGS.contains(entry.name())) {
                    entries.put(entry.name(), entry.value() != null ? entry.value() : "");
                }
            }
        }
        List<Map<String, Object>> partitions = topic.partitions().stream()
            .map(p -> Map.<String, Object>of(
                "partition", p.partition(),
                "leader", p.leader() != null ? p.leader().id() : -1,
                "replicas", p.replicas().stream().map(n -> n.id()).toList(),
                "inSyncReplicas", p.isr().stream().map(n -> n.id()).toList()
            ))
            .toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("name", name);
        result.put("protected", PROTECTED_TOPICS.contains(name));
        result.put("partitions", partitions);
        result.put("retentionMs", configValue(config, entries, "retention.ms", ""));
        result.put("retentionBytes", configValue(config, entries, "retention.bytes", "-1"));
        result.put("cleanupPolicy", configValue(config, entries, "cleanup.policy", "delete"));
        result.put("minInsyncReplicas", configValue(config, entries, "min.insync.replicas", ""));
        result.put("compressionType", configValue(config, entries, "compression.type", "producer"));
        result.put("configs", entries);
        return result;
    }

    public Map<String, Object> create(TopicRequest request) throws ExecutionException, InterruptedException, TimeoutException {
        requireManaged(request.name());
        if (topics().contains(request.name())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El tópico ya existe");
        }
        Map<String, String> topicConfigs = new HashMap<>();
        topicConfigs.put("retention.ms", request.retentionMs().toString());
        topicConfigs.put("cleanup.policy", request.cleanupPolicy());
        topicConfigs.put("min.insync.replicas", request.replicas() >= 3 ? "2" : "1");
        if (request.retentionBytes() != null) {
            topicConfigs.put("retention.bytes", request.retentionBytes().toString());
        }
        NewTopic newTopic = new NewTopic(request.name(), request.partitions(), request.replicas()).configs(topicConfigs);
        admin.createTopics(List.of(newTopic)).all().get(timeout, TimeUnit.SECONDS);
        return describe(request.name());
    }

    public Map<String, Object> deleteTopic(String name) throws ExecutionException, InterruptedException, TimeoutException {
        return deleteTopic(name, false);
    }

    public Map<String, Object> deleteTopic(String name, boolean force) throws ExecutionException, InterruptedException, TimeoutException {
        requireManaged(name);
        if (!topics().contains(name)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El tópico '" + name + "' no existe");
        }
        if (PROTECTED_TOPICS.contains(name) && !force) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "El tópico '" + name + "' forma parte de la topología protegida del clúster; repita la operación con force=true si realmente desea eliminarlo"
            );
        }
        admin.deleteTopics(List.of(name)).all().get(timeout, TimeUnit.SECONDS);
        return Map.of("name", name, "deleted", true, "forced", force);
    }

    public Map<String, Object> partitions(String name, int count) throws ExecutionException, InterruptedException, TimeoutException {
        requireManaged(name);
        int current = admin.describeTopics(List.of(name)).allTopicNames().get(timeout, TimeUnit.SECONDS)
            .get(name).partitions().size();
        if (count <= current) {
            throw new IllegalArgumentException("Las particiones solo pueden aumentar: actual=" + current);
        }
        admin.createPartitions(Map.of(name, NewPartitions.increaseTo(count))).all().get(timeout, TimeUnit.SECONDS);
        return describe(name);
    }

    public Map<String, Object> retention(String name, TopicRetention request) throws ExecutionException, InterruptedException, TimeoutException {
        requireManaged(name);
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
        List<AlterConfigOp> ops = new ArrayList<>();
        ops.add(new AlterConfigOp(new ConfigEntry("retention.ms", request.retentionMs().toString()), AlterConfigOp.OpType.SET));
        ops.add(new AlterConfigOp(new ConfigEntry("cleanup.policy", request.cleanupPolicy()), AlterConfigOp.OpType.SET));
        if (request.retentionBytes() != null) {
            ops.add(new AlterConfigOp(new ConfigEntry("retention.bytes", request.retentionBytes().toString()), AlterConfigOp.OpType.SET));
        }
        admin.incrementalAlterConfigs(Map.of(resource, ops)).all().get(timeout, TimeUnit.SECONDS);
        return describe(name);
    }

    public Map<String, Object> updateConfigs(String name, TopicConfigUpdateRequest request) throws ExecutionException, InterruptedException, TimeoutException {
        requireManaged(name);
        if (request.configs() == null || request.configs().isEmpty()) {
            throw new IllegalArgumentException("Debe indicar al menos una configuración para actualizar");
        }
        List<AlterConfigOp> ops = new ArrayList<>();
        for (Map.Entry<String, String> entry : request.configs().entrySet()) {
            String key = entry.getKey().trim();
            String value = entry.getValue().trim();
            validateTopicConfigEntry(key, value);
            ops.add(new AlterConfigOp(new ConfigEntry(key, value), AlterConfigOp.OpType.SET));
        }
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
        admin.incrementalAlterConfigs(Map.of(resource, ops)).all().get(timeout, TimeUnit.SECONDS);
        return describe(name);
    }

    public Map<String, Object> deleteConfig(String name, String configKey) throws ExecutionException, InterruptedException, TimeoutException {
        requireManaged(name);
        String key = configKey.trim();
        if (!ALLOWED_TOPIC_CONFIGS.contains(key)) {
            String allowed = ALLOWED_TOPIC_CONFIGS.stream().sorted().collect(Collectors.joining(", "));
            throw new IllegalArgumentException("Configuración no administrable: '" + key + "'. Permitidas: " + allowed);
        }
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
        Collection<AlterConfigOp> ops = List.of(new AlterConfigOp(new ConfigEntry(key, ""), AlterConfigOp.OpType.DELETE));
        admin.incrementalAlterConfigs(Map.of(resource, ops)).all().get(timeout, TimeUnit.SECONDS);
        return describe(name);
    }

    public List<String> reconcile() throws ExecutionException, InterruptedException, TimeoutException {
        Set<String> existing = new HashSet<>(topics());
        short cappedReplicas = (short) Math.min(replicas, (short) 3);
        List<TopicRequest> defaults = List.of(
            new TopicRequest("tutorial-particiones", 3, cappedReplicas),
            new TopicRequest("shipments.events", replicas),
            new TopicRequest("audit.timeline", replicas, 2592000000L, "compact,delete"),
            new TopicRequest("catalog.events", replicas),
            new TopicRequest("shipments.events.report.DLT", replicas, 1209600000L),
            new TopicRequest("shipments.events.audit.DLT", replicas, 1209600000L),
            new TopicRequest("audit.timeline.audit.DLT", replicas, 1209600000L)
        );
        for (TopicRequest req : defaults) {
            if (!existing.contains(req.name())) {
                try {
                    create(req);
                } catch (ResponseStatusException ignored) {
                }
            }
        }
        return topics();
    }

    public List<String> reconcileTuningAndErrorTopics() throws ExecutionException, InterruptedException, TimeoutException {
        Set<String> existing = new HashSet<>(topics());
        short cappedReplicas = (short) Math.min(replicas, (short) 3);
        List<TopicRequest> extras = List.of(
            new TopicRequest("sensor-topic", 3, cappedReplicas, 300000L, "delete", null),
            new TopicRequest("ordenes-creadas", 3, cappedReplicas),
            new TopicRequest("ordenes-creadas.DLT", 3, cappedReplicas, 1209600000L, "delete", null),
            new TopicRequest("catalog.events.audit.DLT", 3, cappedReplicas, 1209600000L, "delete", null)
        );
        for (TopicRequest req : extras) {
            if (!existing.contains(req.name())) {
                try {
                    create(req);
                } catch (ResponseStatusException ignored) {
                }
            }
        }
        return topics();
    }

    @SuppressWarnings("deprecation")
    public List<Map<String, Object>> listGroups() throws ExecutionException, InterruptedException, TimeoutException {
        return admin.listConsumerGroups().all().get(timeout, TimeUnit.SECONDS).stream()
            .filter(listing -> managedGroup(listing.groupId()))
            .sorted(Comparator.comparing(ConsumerGroupListing::groupId))
            .map(listing -> {
                String state = listing.groupState() != null
                    ? listing.groupState().map(Enum::name).orElse("UNKNOWN")
                    : "UNKNOWN";
                return Map.<String, Object>of(
                    "groupId", listing.groupId(),
                    "isSimpleConsumerGroup", listing.isSimpleConsumerGroup(),
                    "state", state
                );
            })
            .toList();
    }

    public Map<String, Object> describeGroup(String group) throws ExecutionException, InterruptedException, TimeoutException {
        requireManagedGroup(group);
        ConsumerGroupDescription desc = admin.describeConsumerGroups(List.of(group)).all().get(timeout, TimeUnit.SECONDS).get(group);
        if (desc == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Grupo '" + group + "' no encontrado");
        }
        List<Map<String, Object>> offsets = lag(group);
        Collection<MemberDescription> rawMembers = desc.members() != null ? desc.members() : List.of();
        List<Map<String, Object>> members = rawMembers.stream()
            .map(m -> {
                List<String> assigned = (m.assignment() != null && m.assignment().topicPartitions() != null)
                    ? m.assignment().topicPartitions().stream()
                        .map(tp -> tp.topic() + "[" + tp.partition() + "]")
                        .sorted()
                        .toList()
                    : List.of();
                return Map.<String, Object>of(
                    "memberId", m.consumerId() != null ? m.consumerId() : "",
                    "clientId", m.clientId() != null ? m.clientId() : "",
                    "host", m.host() != null ? m.host() : "",
                    "assignedPartitions", assigned
                );
            })
            .toList();

        long totalLag = offsets.stream()
            .mapToLong(o -> ((Number) o.get("lag")).longValue())
            .sum();

        Map<String, Object> coordinator = desc.coordinator() != null
            ? Map.of("id", desc.coordinator().id(), "host", desc.coordinator().host(), "port", desc.coordinator().port())
            : Map.of();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("groupId", desc.groupId());
        result.put("state", desc.groupState() != null ? desc.groupState().name() : "UNKNOWN");
        result.put("protected", PROTECTED_GROUPS.contains(group));
        result.put("isSimpleConsumerGroup", desc.isSimpleConsumerGroup());
        result.put("partitionAssignor", desc.partitionAssignor() != null ? desc.partitionAssignor() : "");
        result.put("coordinator", coordinator);
        result.put("members", members);
        result.put("partitions", offsets);
        result.put("totalLag", totalLag);
        return result;
    }

    public Map<String, Object> resetGroupOffsets(String group, ResetOffsetsRequest request)
        throws ExecutionException, InterruptedException, TimeoutException {
        requireManagedGroup(group);
        String topic = request.topic().trim();
        requireManaged(topic);
        String strategy = request.strategy().trim().toLowerCase();
        if (!Set.of("earliest", "latest").contains(strategy)) {
            throw new IllegalArgumentException("La estrategia de reinicio debe ser earliest o latest");
        }

        ConsumerGroupDescription desc = admin.describeConsumerGroups(List.of(group)).all().get(timeout, TimeUnit.SECONDS).get(group);
        if (desc == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Grupo '" + group + "' no encontrado");
        }
        String state = desc.groupState() != null ? desc.groupState().name() : "UNKNOWN";
        if (!Set.of("EMPTY", "DEAD").contains(state) && desc.members() != null && !desc.members().isEmpty()) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "El grupo '" + group + "' tiene consumidores activos (estado=" + state + "); detenga el consumidor antes de reiniciar sus offsets"
            );
        }

        TopicDescription topicDesc = admin.describeTopics(List.of(topic)).allTopicNames().get(timeout, TimeUnit.SECONDS).get(topic);
        if (topicDesc == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tópico '" + topic + "' no encontrado");
        }
        OffsetSpec spec = "earliest".equals(strategy) ? OffsetSpec.earliest() : OffsetSpec.latest();
        Map<TopicPartition, OffsetSpec> specMap = new LinkedHashMap<>();
        for (var p : topicDesc.partitions()) {
            specMap.put(new TopicPartition(topic, p.partition()), spec);
        }
        Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> listed = admin.listOffsets(specMap).all().get(timeout, TimeUnit.SECONDS);
        Map<TopicPartition, OffsetAndMetadata> targetOffsets = new LinkedHashMap<>();
        for (Map.Entry<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> entry : listed.entrySet()) {
            targetOffsets.put(entry.getKey(), new OffsetAndMetadata(entry.getValue().offset()));
        }

        admin.alterConsumerGroupOffsets(group, targetOffsets).all().get(timeout, TimeUnit.SECONDS);
        List<Map<String, Object>> partitionResults = targetOffsets.entrySet().stream()
            .map(e -> Map.<String, Object>of("partition", e.getKey().partition(), "newOffset", e.getValue().offset()))
            .toList();
        return Map.of(
            "groupId", group,
            "topic", topic,
            "strategy", strategy,
            "partitions", partitionResults
        );
    }

    public Map<String, Object> deleteGroup(String group) throws ExecutionException, InterruptedException, TimeoutException {
        return deleteGroup(group, false);
    }

    public Map<String, Object> deleteGroup(String group, boolean force) throws ExecutionException, InterruptedException, TimeoutException {
        requireManagedGroup(group);
        if (PROTECTED_GROUPS.contains(group) && !force) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "El grupo '" + group + "' pertenece a un consumidor crítico del dominio; repita con force=true si realmente desea eliminarlo"
            );
        }
        ConsumerGroupDescription desc = admin.describeConsumerGroups(List.of(group)).all().get(timeout, TimeUnit.SECONDS).get(group);
        if (desc == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Grupo '" + group + "' no encontrado");
        }
        String state = desc.groupState() != null ? desc.groupState().name() : "UNKNOWN";
        if (!Set.of("EMPTY", "DEAD").contains(state) && desc.members() != null && !desc.members().isEmpty()) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "El grupo '" + group + "' tiene consumidores activos (estado=" + state + ") y no puede eliminarse mientras esté activo"
            );
        }
        admin.deleteConsumerGroups(List.of(group)).all().get(timeout, TimeUnit.SECONDS);
        return Map.of("groupId", group, "deleted", true, "forced", force);
    }

    public List<Map<String, Object>> lag(String group) throws ExecutionException, InterruptedException, TimeoutException {
        requireManagedGroup(group);
        Map<TopicPartition, OffsetAndMetadata> allOffsets = admin.listConsumerGroupOffsets(group)
            .partitionsToOffsetAndMetadata().get(timeout, TimeUnit.SECONDS);
        Map<TopicPartition, OffsetAndMetadata> offsets = new LinkedHashMap<>();
        for (Map.Entry<TopicPartition, OffsetAndMetadata> entry : allOffsets.entrySet()) {
            if (managed(entry.getKey().topic())) {
                offsets.put(entry.getKey(), entry.getValue());
            }
        }
        if (offsets.isEmpty()) {
            return List.of();
        }
        Map<TopicPartition, OffsetSpec> latestSpecs = new LinkedHashMap<>();
        for (TopicPartition tp : offsets.keySet()) {
            latestSpecs.put(tp, OffsetSpec.latest());
        }
        Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> ends = admin.listOffsets(latestSpecs).all().get(timeout, TimeUnit.SECONDS);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map.Entry<TopicPartition, OffsetAndMetadata> entry : offsets.entrySet()) {
            TopicPartition partition = entry.getKey();
            OffsetAndMetadata offset = entry.getValue();
            long endOffset = ends.get(partition).offset();
            result.add(Map.of(
                "topic", partition.topic(),
                "partition", partition.partition(),
                "committedOffset", offset.offset(),
                "endOffset", endOffset,
                "lag", Math.max(0L, endOffset - offset.offset())
            ));
        }
        return result;
    }

    private String configValue(Config config, Map<String, String> entries, String key, String fallback) {
        if (config != null && config.get(key) != null && config.get(key).value() != null) {
            return config.get(key).value();
        }
        return entries.getOrDefault(key, fallback);
    }

    private void validateTopicConfigEntry(String key, String value) {
        if (!ALLOWED_TOPIC_CONFIGS.contains(key)) {
            String allowed = ALLOWED_TOPIC_CONFIGS.stream().sorted().collect(Collectors.joining(", "));
            throw new IllegalArgumentException("Configuración no administrable: '" + key + "'. Permitidas: " + allowed);
        }
        if (value.isEmpty()) {
            throw new IllegalArgumentException("El valor de '" + key + "' no puede estar vacío");
        }
        switch (key) {
            case "retention.ms", "segment.ms" -> {
                long ms = parseLongOrThrow(value, "'" + key + "' debe ser un número entero en milisegundos");
                if (ms < 60_000L || ms > 2_592_000_000L) {
                    throw new IllegalArgumentException("'" + key + "' debe estar entre 60000 y 2592000000 ms");
                }
            }
            case "retention.bytes" -> {
                long bytes = parseLongOrThrow(value, "'retention.bytes' debe ser entero (-1 o >= 1048576)");
                if (bytes != -1L && bytes < 1_048_576L) {
                    throw new IllegalArgumentException("'retention.bytes' debe ser -1 o al menos 1048576 bytes");
                }
            }
            case "max.message.bytes" -> {
                long bytes = parseLongOrThrow(value, "'max.message.bytes' debe ser entero");
                if (bytes < 1024L || bytes > 10_485_760L) {
                    throw new IllegalArgumentException("'max.message.bytes' debe estar entre 1024 y 10485760 bytes");
                }
            }
            case "min.insync.replicas" -> {
                int isr = parseIntOrThrow(value, "'min.insync.replicas' debe ser entero");
                if (isr < 1 || isr > 3) {
                    throw new IllegalArgumentException("'min.insync.replicas' debe estar entre 1 y 3");
                }
            }
            case "cleanup.policy" -> {
                if (!Set.of("delete", "compact", "compact,delete").contains(value)) {
                    throw new IllegalArgumentException("'cleanup.policy' debe ser delete, compact o compact,delete");
                }
            }
            case "compression.type" -> {
                if (!Set.of("producer", "uncompressed", "snappy", "lz4", "zstd", "gzip").contains(value)) {
                    throw new IllegalArgumentException("'compression.type' inválido: '" + value + "'");
                }
            }
            default -> {
            }
        }
    }

    private long parseLongOrThrow(String value, String message) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(message, ex);
        }
    }

    private int parseIntOrThrow(String value, String message) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(message, ex);
        }
    }

    private boolean managed(String name) {
        return CORE_TOPICS.contains(name)
            || STREAMS_TOPICS.contains(name)
            || (name.length() <= 249 && CUSTOM_TOPIC_PATTERN.matcher(name).matches())
            || (name.endsWith(".DLT") && name.length() <= 249 && DLT_TOPIC_PATTERN.matcher(name).matches());
    }

    private void requireManaged(String name) {
        if (!managed(name)) {
            throw new IllegalArgumentException("Tópico fuera del dominio RutaExpress");
        }
    }

    private boolean managedGroup(String group) {
        return MANAGED_GROUP_PATTERN.matcher(group).matches();
    }

    private void requireManagedGroup(String group) {
        if (!managedGroup(group)) {
            throw new IllegalArgumentException("Grupo fuera del dominio RutaExpress");
        }
    }
}
