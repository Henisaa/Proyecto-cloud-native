package com.rutaexpress.kafkaadmin;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.CreateTopicsResult;
import org.apache.kafka.clients.admin.ListTopicsResult;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.serialization.Serde;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TestOutputTopic;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.TopologyTestDriver;
import org.apache.kafka.streams.state.ReadOnlyKeyValueStore;
import org.apache.kafka.streams.state.ReadOnlyWindowStore;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KafkaStreamsServiceTests {

    @Test
    void topologiaKafkaStreamsEjecutaMapFilterBranchCountReduceVentanasYActualizaStateStores() {
        KafkaStreamsService service = new KafkaStreamsService(false);
        Topology topology = service.buildTopology();
        Properties props = service.streamsProperties();

        try (TopologyTestDriver driver = new TopologyTestDriver(topology, props)) {
            Serde<String> stringSerde = Serdes.String();
            Serde<Long> longSerde = Serdes.Long();

            TestInputTopic<String, String> inputTopic = driver.createInputTopic(
                KafkaStreamsService.INPUT_TOPIC,
                stringSerde.serializer(),
                stringSerde.serializer()
            );
            TestOutputTopic<String, String> estandarOut = driver.createOutputTopic(
                KafkaStreamsService.TOPIC_RAMA_ESTANDAR,
                stringSerde.deserializer(),
                stringSerde.deserializer()
            );
            TestOutputTopic<String, String> prioritarioOut = driver.createOutputTopic(
                KafkaStreamsService.TOPIC_RAMA_PRIORITARIA,
                stringSerde.deserializer(),
                stringSerde.deserializer()
            );
            TestOutputTopic<String, String> alertasOut = driver.createOutputTopic(
                KafkaStreamsService.TOPIC_ALERTAS_FILTRADAS,
                stringSerde.deserializer(),
                stringSerde.deserializer()
            );
            TestOutputTopic<String, Long> conteoServicioOut = driver.createOutputTopic(
                KafkaStreamsService.TOPIC_CONTEO_SERVICIO,
                stringSerde.deserializer(),
                longSerde.deserializer()
            );
            TestOutputTopic<String, String> acumuladoZonaOut = driver.createOutputTopic(
                KafkaStreamsService.TOPIC_ACUMULADO_ZONA,
                stringSerde.deserializer(),
                stringSerde.deserializer()
            );

            Instant baseTime = Instant.parse("2026-11-03T15:00:10Z");

            // 1) Envío EXPRESS en zona NORTE (alta prioridad -> activa filter y va a rama prioritaria)
            inputTopic.pipeInput(
                "env-1",
                """
                    {"shipmentId":"env-1","serviceType":"EXPRESS","status":"ACEPTADO","zone":"NORTE","weightKg":15.0,"packagesCount":3,"price":20000.0}
                    """,
                baseTime
            );

            // 2) Envío ESTANDAR ligero en zona CENTRO (va a rama estándar)
            inputTopic.pipeInput(
                "env-2",
                """
                    {"shipmentId":"env-2","serviceType":"ESTANDAR","status":"EN_TRANSITO","zone":"CENTRO","weightKg":3.0,"packagesCount":1,"price":4500.0}
                    """,
                baseTime.plusSeconds(20)
            );

            // 3) Segundo envío EXPRESS en zona NORTE (suma en reduce de NORTE y count de EXPRESS)
            inputTopic.pipeInput(
                "env-3",
                """
                    {"shipmentId":"env-3","serviceType":"EXPRESS","status":"ENTREGADO","zone":"NORTE","weightKg":10.5,"packagesCount":2,"price":15000.0}
                    """,
                baseTime.plusSeconds(45)
            );

            assertThat(estandarOut.readValuesToList()).hasSize(1);
            assertThat(prioritarioOut.readValuesToList()).hasSize(2);
            assertThat(alertasOut.readValuesToList()).hasSize(2);
            assertThat(conteoServicioOut.readKeyValuesToMap().get("EXPRESS")).isEqualTo(2L);
            assertThat(acumuladoZonaOut.readValuesToList()).isNotEmpty();

            ReadOnlyKeyValueStore<String, Long> servicioStore =
                driver.getKeyValueStore(KafkaStreamsService.STORE_CONTEO_SERVICIO);
            ReadOnlyKeyValueStore<String, Long> estadoStore =
                driver.getKeyValueStore(KafkaStreamsService.STORE_CONTEO_ESTADO);
            ReadOnlyKeyValueStore<String, String> zonaStore =
                driver.getKeyValueStore(KafkaStreamsService.STORE_ACUMULADO_ZONA);
            ReadOnlyWindowStore<String, Long> tumblingStore =
                driver.getWindowStore(KafkaStreamsService.STORE_VENTANA_TUMBLING_ZONA);
            ReadOnlyWindowStore<String, Long> hoppingStore =
                driver.getWindowStore(KafkaStreamsService.STORE_VENTANA_HOPPING_SERVICIO);

            ResumenStreamsEstadoDto estado = service.extraerEstadoDeStores(
                servicioStore,
                estadoStore,
                zonaStore,
                tumblingStore,
                hoppingStore
            );

            assertThat(estado.applicationId()).isEqualTo(KafkaStreamsService.APPLICATION_ID);
            assertThat(estado.countsByService().get("EXPRESS")).isEqualTo(2L);
            assertThat(estado.countsByService().get("ESTANDAR")).isEqualTo(1L);
            assertThat(estado.countsByStatus().get("ENTREGADO")).isEqualTo(1L);

            AcumuladoZonaState norte = estado.reducedByZone().stream()
                .filter(z -> "NORTE".equals(z.zone()))
                .findFirst()
                .orElseThrow();
            assertThat(norte.totalShipments()).isEqualTo(2L);
            assertThat(norte.totalPackages()).isEqualTo(5);
            assertThat(norte.totalWeightKg()).isEqualTo(25.5);
            assertThat(norte.totalRevenue()).isEqualTo(35000.0);

            assertThat(estado.tumblingWindowsByZone()).isNotEmpty();
            assertThat(estado.hoppingWindowsByService()).isNotEmpty();
            assertThat(estado.recentAlertsAndFiltered()).hasSize(2);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void simularEscenarioYConsultarEstadoFuncionanEnModoLocalSinBrokerActivo() {
        KafkaTemplate<String, String> template = mock(KafkaTemplate.class);
        KafkaStreamsService service = new KafkaStreamsService(template);

        List<EventoEnvioStream> rafaga = service.simularEscenario("rafaga");
        List<EventoEnvioStream> prioritario = service.simularEscenario("prioritario");
        List<EventoEnvioStream> estandar = service.simularEscenario("estandar");

        assertThat(rafaga).hasSize(5);
        assertThat(prioritario).hasSize(1);
        assertThat(estandar).hasSize(1);

        ResumenStreamsEstadoDto estado = service.consultarEstado();
        assertThat(estado.totalProcessed()).isEqualTo(7L);
        assertThat(estado.countsByService()).containsKeys("EXPRESS", "ESTANDAR", "MISMO_DIA");
        assertThat(estado.reducedByZone()).isNotEmpty();
        assertThat(estado.tumblingWindowsByZone()).isNotEmpty();
        assertThat(estado.hoppingWindowsByService()).isNotEmpty();
        assertThat(estado.branchCounts().get("rama-estandar")).isGreaterThan(0L);
        assertThat(estado.branchCounts().get("rama-prioritaria")).isGreaterThan(0L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void asegurarTopicosStreamsCreaTopicosFaltantesConFactorDeReplicacionConfiguradoYMinInsyncReplicas() throws Exception {
        AdminClient admin = mock(AdminClient.class);
        ListTopicsResult listResult = mock(ListTopicsResult.class);
        CreateTopicsResult createResult = mock(CreateTopicsResult.class);
        when(admin.listTopics()).thenReturn(listResult);
        when(listResult.names()).thenReturn(KafkaFuture.completedFuture(Set.of()));
        when(admin.createTopics(anyCollection())).thenReturn(createResult);
        when(createResult.all()).thenReturn(KafkaFuture.completedFuture(null));

        KafkaStreamsService service = new KafkaStreamsService(admin, false, (short) 3);
        service.asegurarTopicosStreams();

        ArgumentCaptor<Collection<NewTopic>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(admin).createTopics(captor.capture());
        assertThat(captor.getValue()).hasSize(7);
        assertThat(captor.getValue()).allSatisfy(topic -> {
            assertThat(topic.replicationFactor()).isEqualTo((short) 3);
            assertThat(topic.numPartitions()).isEqualTo(3);
            assertThat(topic.configs().get("min.insync.replicas")).isEqualTo("2");
        });
    }
}
