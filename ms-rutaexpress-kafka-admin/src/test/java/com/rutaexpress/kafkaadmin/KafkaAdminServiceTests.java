package com.rutaexpress.kafkaadmin;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ConsumerGroupListing;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.MemberAssignment;
import org.apache.kafka.clients.admin.MemberDescription;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.GroupState;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.config.ConfigResource;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class KafkaAdminServiceTests {

    private final AdminClient admin = mock(AdminClient.class, RETURNS_DEEP_STUBS);
    private final KafkaAdminService service = new KafkaAdminService(admin, (short) 3, 2L);

    @Test
    void soloListaTopicosPropiosYDltValidosEnOrden() throws Exception {
        when(admin.listTopics().names()).thenReturn(KafkaFuture.completedFuture(Set.of(
            "catalog.events", "shipments.events", "audit.timeline", "shipments.events.report.DLT",
            "other.DLT", "system", "shipments.events." + "x".repeat(250) + ".DLT", "shipments.events.bad name.DLT"
        )));
        assertThat(service.topics()).containsExactly(
            "audit.timeline", "catalog.events", "shipments.events", "shipments.events.report.DLT"
        );
    }

    @Test
    void rechazaCambiosFueraDelDominioAntesDeConsultarKafka() {
        List<ThrowingCallable> operations = List.of(
            () -> service.describe("system"),
            () -> service.create(new TopicRequest("system")),
            () -> service.partitions("system", 3),
            () -> service.retention("other.DLT", new TopicRetention(86400000L, "delete")),
            () -> service.lag("another-group")
        );
        for (ThrowingCallable op : operations) {
            assertThatThrownBy(op).isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(admin);
    }

    @Test
    void unTopicoExistenteRespondeConflictoSinCrearloDeNuevo() {
        when(admin.listTopics().names()).thenReturn(KafkaFuture.completedFuture(Set.of("shipments.events")));
        assertThatThrownBy(() -> service.create(new TopicRequest("shipments.events")))
            .isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("409");
    }

    @Test
    void reconciliarEsIdempotenteCuandoLaTopologiaYaExiste() throws Exception {
        Set<String> topics = Set.of(
            "tutorial-particiones", "shipments.events", "audit.timeline", "catalog.events",
            "shipments.events.report.DLT", "shipments.events.audit.DLT", "audit.timeline.audit.DLT"
        );
        when(admin.listTopics().names()).thenReturn(KafkaFuture.completedFuture(topics));
        assertThat(service.reconcile()).containsExactlyElementsOf(topics.stream().sorted().toList());
    }

    @Test
    void grupoPropioSinOffsetsDevuelveListaVacia() throws Exception {
        when(admin.listConsumerGroupOffsets("ms-rutaexpress-audit-group").partitionsToOffsetAndMetadata())
            .thenReturn(KafkaFuture.completedFuture(Map.of()));
        assertThat(service.lag("ms-rutaexpress-audit-group")).isEmpty();
    }

    @Test
    void permiteConsultarLagParaMiGrupoEducativoYRutaexpressStreamsProcessor() throws Exception {
        when(admin.listConsumerGroupOffsets("mi-grupo-educativo").partitionsToOffsetAndMetadata())
            .thenReturn(KafkaFuture.completedFuture(Map.of()));
        when(admin.listConsumerGroupOffsets("rutaexpress-streams-processor").partitionsToOffsetAndMetadata())
            .thenReturn(KafkaFuture.completedFuture(Map.of()));
        assertThat(service.lag("mi-grupo-educativo")).isEmpty();
        assertThat(service.lag("rutaexpress-streams-processor")).isEmpty();
    }

    @Test
    void clusterDevuelveIdentificadorYNodosSinFiltrarDatosInventados() throws Exception {
        when(admin.describeCluster().clusterId()).thenReturn(KafkaFuture.completedFuture("ci-cluster"));
        when(admin.describeCluster().nodes()).thenReturn(KafkaFuture.completedFuture(List.of(new Node(1, "kafka-1", 29092))));
        Map<String, Object> cluster = service.cluster();
        assertThat(cluster.get("clusterId")).isEqualTo("ci-cluster");
        assertThat(cluster.get("nodes").toString()).contains("kafka-1", "29092");
    }

    @Test
    void noSePermiteReducirParticiones() {
        TopicDescription topic = new TopicDescription("shipments.events", false, List.of(
            new TopicPartitionInfo(0, new Node(1, "kafka", 29092), List.of(), List.of())
        ));
        when(admin.describeTopics(List.of("shipments.events")).allTopicNames())
            .thenReturn(KafkaFuture.completedFuture(Map.of("shipments.events", topic)));
        assertThatThrownBy(() -> service.partitions("shipments.events", 1))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("solo pueden aumentar");
    }

    @Test
    void creaActualizaConfiguracionRestableceYEliminaTopicoPersonalizadoConProteccionDeNucleo() throws Exception {
        String customTopic = "rutaexpress.demo.ep5";
        Node node = new Node(1, "kafka-1", 29092);
        TopicDescription topicDesc = new TopicDescription(customTopic, false, List.of(
            new TopicPartitionInfo(0, node, List.of(node), List.of(node))
        ));
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, customTopic);
        Config cfg = new Config(List.of(
            new ConfigEntry("retention.ms", "300000"),
            new ConfigEntry("retention.bytes", "52428800"),
            new ConfigEntry("cleanup.policy", "compact"),
            new ConfigEntry("min.insync.replicas", "2")
        ));

        when(admin.listTopics().names()).thenReturn(KafkaFuture.completedFuture(Set.of("shipments.events")));
        when(admin.createTopics(anyCollection()).all()).thenReturn(KafkaFuture.completedFuture(null));
        when(admin.describeTopics(List.of(customTopic)).allTopicNames())
            .thenReturn(KafkaFuture.completedFuture(Map.of(customTopic, topicDesc)));
        when(admin.describeConfigs(List.of(resource)).all())
            .thenReturn(KafkaFuture.completedFuture(Map.of(resource, cfg)));
        when(admin.incrementalAlterConfigs(anyMap()).all()).thenReturn(KafkaFuture.completedFuture(null));
        when(admin.deleteTopics(anyCollection()).all()).thenReturn(KafkaFuture.completedFuture(null));

        Map<String, Object> created = service.create(
            new TopicRequest(customTopic, null, null, null, "compact", 52428800L)
        );
        assertThat(created.get("name")).isEqualTo(customTopic);
        assertThat(created.get("protected")).isEqualTo(false);
        assertThat(created.get("retentionBytes")).isEqualTo("52428800");

        Map<String, Object> updated = service.updateConfigs(
            customTopic,
            new TopicConfigUpdateRequest(Map.of("retention.ms", "600000", "cleanup.policy", "compact,delete"))
        );
        assertThat(updated.get("name")).isEqualTo(customTopic);

        Map<String, Object> reset = service.deleteConfig(customTopic, "retention.ms");
        assertThat(reset.get("name")).isEqualTo(customTopic);

        // Protección de tópico núcleo sin force=true -> 409; inexistente -> 404
        when(admin.listTopics().names()).thenReturn(KafkaFuture.completedFuture(Set.of("shipments.events", customTopic)));
        assertThatThrownBy(() -> service.deleteTopic("shipments.events", false))
            .isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("409");
        assertThatThrownBy(() -> service.deleteTopic("rutaexpress.noexiste", false))
            .isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("404");

        Map<String, Object> deleted = service.deleteTopic(customTopic, false);
        assertThat(deleted.get("deleted")).isEqualTo(true);

        // Validaciones negativas de configuración
        assertThatThrownBy(() -> service.updateConfigs(customTopic, new TopicConfigUpdateRequest(Map.of("unknown.key", "1"))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.updateConfigs(customTopic, new TopicConfigUpdateRequest(Map.of("retention.ms", "100"))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.updateConfigs(customTopic, new TopicConfigUpdateRequest(Map.of("cleanup.policy", "invalid"))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.deleteConfig(customTopic, "unknown.key"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @SuppressWarnings({"deprecation", "unchecked"})
    @Test
    void listaEInspeccionaConsumerGroupsDelDominioIncluyendoMiembrosYLagTotal() throws Exception {
        ConsumerGroupListing listingAudit = mock(ConsumerGroupListing.class);
        when(listingAudit.groupId()).thenReturn("ms-rutaexpress-audit-group");
        when(listingAudit.isSimpleConsumerGroup()).thenReturn(false);
        when(listingAudit.groupState()).thenReturn(Optional.of(GroupState.STABLE));

        ConsumerGroupListing listingForeign = mock(ConsumerGroupListing.class);
        when(listingForeign.groupId()).thenReturn("otro-grupo-externo");
        when(listingForeign.isSimpleConsumerGroup()).thenReturn(false);
        when(listingForeign.groupState()).thenReturn(Optional.of(GroupState.EMPTY));

        when(admin.listConsumerGroups().all()).thenReturn(KafkaFuture.completedFuture(List.of(listingAudit, listingForeign)));

        List<Map<String, Object>> groups = service.listGroups();
        assertThat(groups).hasSize(1);
        assertThat(groups.get(0).get("groupId")).isEqualTo("ms-rutaexpress-audit-group");
        assertThat(groups.get(0).get("state")).isEqualTo("STABLE");

        MemberDescription member = mock(MemberDescription.class);
        when(member.consumerId()).thenReturn("consumer-1");
        when(member.clientId()).thenReturn("audit-app");
        when(member.host()).thenReturn("/10.0.0.5");
        when(member.assignment()).thenReturn(new MemberAssignment(Set.of(new TopicPartition("shipments.events", 0))));

        ConsumerGroupDescription desc = mock(ConsumerGroupDescription.class);
        when(desc.groupId()).thenReturn("ms-rutaexpress-audit-group");
        when(desc.groupState()).thenReturn(GroupState.STABLE);
        when(desc.isSimpleConsumerGroup()).thenReturn(false);
        when(desc.partitionAssignor()).thenReturn("CooperativeStickyAssignor");
        when(desc.coordinator()).thenReturn(new Node(1, "kafka-1", 29092));
        when(desc.members()).thenReturn(List.of(member));

        when(admin.describeConsumerGroups(List.of("ms-rutaexpress-audit-group")).all())
            .thenReturn(KafkaFuture.completedFuture(Map.of("ms-rutaexpress-audit-group", desc)));
        when(admin.listConsumerGroupOffsets("ms-rutaexpress-audit-group").partitionsToOffsetAndMetadata())
            .thenReturn(KafkaFuture.completedFuture(Map.of()));

        Map<String, Object> detail = service.describeGroup("ms-rutaexpress-audit-group");
        assertThat(detail.get("state")).isEqualTo("STABLE");
        assertThat(detail.get("protected")).isEqualTo(true);
        assertThat(detail.get("partitionAssignor")).isEqualTo("CooperativeStickyAssignor");
        assertThat(detail.get("totalLag")).isEqualTo(0L);
        List<Map<String, Object>> members = (List<Map<String, Object>>) detail.get("members");
        assertThat(members).hasSize(1);
        assertThat(members.get(0).get("assignedPartitions")).isEqualTo(List.of("shipments.events[0]"));

        // Un grupo con consumidores activos (STABLE) no permite resetear offsets ni eliminarse -> 409
        assertThatThrownBy(() ->
            service.resetGroupOffsets("ms-rutaexpress-audit-group", new ResetOffsetsRequest("shipments.events", "earliest"))
        ).isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");

        assertThatThrownBy(() ->
            service.deleteGroup("ms-rutaexpress-audit-group", true)
        ).isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");

        // Un grupo protegido sin force=true responde 409 aunque esté EMPTY
        assertThatThrownBy(() ->
            service.deleteGroup("ms-rutaexpress-audit-group", false)
        ).isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");

        // Un grupo no protegido en estado EMPTY permite resetear offsets y eliminarse
        ConsumerGroupDescription emptyDesc = mock(ConsumerGroupDescription.class);
        when(emptyDesc.groupId()).thenReturn("mi-grupo-educativo");
        when(emptyDesc.groupState()).thenReturn(GroupState.EMPTY);
        when(emptyDesc.members()).thenReturn(List.of());

        Node node = new Node(1, "kafka-1", 29092);
        TopicPartition tp = new TopicPartition("tutorial-particiones", 0);
        TopicDescription topicDesc = new TopicDescription(
            "tutorial-particiones",
            false,
            List.of(new TopicPartitionInfo(0, node, List.of(node), List.of(node)))
        );
        ListOffsetsResult.ListOffsetsResultInfo offsetResult = mock(ListOffsetsResult.ListOffsetsResultInfo.class);
        when(offsetResult.offset()).thenReturn(0L);

        when(admin.describeConsumerGroups(List.of("mi-grupo-educativo")).all())
            .thenReturn(KafkaFuture.completedFuture(Map.of("mi-grupo-educativo", emptyDesc)));
        when(admin.describeTopics(List.of("tutorial-particiones")).allTopicNames())
            .thenReturn(KafkaFuture.completedFuture(Map.of("tutorial-particiones", topicDesc)));
        when(admin.listOffsets(anyMap()).all())
            .thenReturn(KafkaFuture.completedFuture(Map.of(tp, offsetResult)));
        when(admin.alterConsumerGroupOffsets(eq("mi-grupo-educativo"), anyMap()).all())
            .thenReturn(KafkaFuture.completedFuture(null));
        when(admin.deleteConsumerGroups(List.of("mi-grupo-educativo")).all())
            .thenReturn(KafkaFuture.completedFuture(null));

        Map<String, Object> resetRes = service.resetGroupOffsets(
            "mi-grupo-educativo",
            new ResetOffsetsRequest("tutorial-particiones", "earliest")
        );
        assertThat(resetRes.get("groupId")).isEqualTo("mi-grupo-educativo");
        assertThat(resetRes.get("strategy")).isEqualTo("earliest");

        Map<String, Object> delRes = service.deleteGroup("mi-grupo-educativo", false);
        assertThat(delRes.get("deleted")).isEqualTo(true);
    }
}
