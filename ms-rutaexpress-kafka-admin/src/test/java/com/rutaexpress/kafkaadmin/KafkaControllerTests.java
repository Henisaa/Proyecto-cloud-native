package com.rutaexpress.kafkaadmin;

import org.apache.kafka.common.Cluster;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.PartitionInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(KafkaController.class)
@Import({SeguridadConfig.class, KafkaStreamsService.class})
class KafkaControllerTests {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private KafkaTemplate<String, String> kafkaTemplate;

    @MockitoBean
    private KafkaTutorialConsumer consumer;

    @MockitoBean
    private JwtDecoder decoder;

    @Test
    void endpointsDeApiKafkaExigenJwtYRolAdmin() throws Exception {
        mvc.perform(get("/api/kafka/health")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/kafka/send").param("message", "Mensaje1")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = {"CLIENTE"})
    void endpointsDeApiKafkaRechazanRolSinPrivilegiosDeAdministrador() throws Exception {
        mvc.perform(get("/api/kafka/health")).andExpect(status().isForbidden());
        mvc.perform(get("/api/kafka/messages")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = {"ADMIN"})
    void healthRespondeConRolAdminConMensajeTutorial() throws Exception {
        mvc.perform(get("/api/kafka/health"))
            .andExpect(status().isOk())
            .andExpect(content().string("Aplicación de Kafka Tutorial está corriendo en puerto 8888"));
    }

    @Test
    @WithMockUser(roles = {"ADMIN"})
    void sendSinKeyRealizaDistribucionAutomatica() throws Exception {
        mvc.perform(get("/api/kafka/send").param("message", "Mensaje1"))
            .andExpect(status().isOk())
            .andExpect(content().string("Mensaje enviado al topic 'tutorial-particiones' (sin key - distribución automática) | MENSAJE: Mensaje1"));

        verify(kafkaTemplate).send("tutorial-particiones", "Mensaje1");
    }

    @Test
    @WithMockUser(roles = {"ADMIN"})
    void sendConKeyGarantizaStickyPartitioning() throws Exception {
        mvc.perform(get("/api/kafka/send").param("message", "Paso1-Creada").param("key", "orden-555"))
            .andExpect(status().isOk())
            .andExpect(content().string("Mensaje enviado al topic 'tutorial-particiones' con KEY: orden-555 | MENSAJE: Paso1-Creada"));

        verify(kafkaTemplate).send("tutorial-particiones", "orden-555", "Paso1-Creada");
    }

    @Test
    @WithMockUser(roles = {"ADMIN"})
    void sendViaPostSoportaMensajeYKey() throws Exception {
        mvc.perform(post("/api/kafka/send").param("message", "Paso2-Pagada").param("key", "orden-555"))
            .andExpect(status().isOk())
            .andExpect(content().string("Mensaje enviado: Paso2-Pagada Key: orden-555"));

        verify(kafkaTemplate).send("tutorial-particiones", "orden-555", "Paso2-Pagada");
    }

    @Test
    @WithMockUser(roles = {"ADMIN"})
    void messagesDevuelveHistorialDelConsumidor() throws Exception {
        when(consumer.ultimosMensajes()).thenReturn(List.of(
            new MensajeRecibido(1, 0L, "orden-555", "Paso1-Creada")
        ));

        mvc.perform(get("/api/kafka/messages"))
            .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = {"ADMIN"})
    void streamsStateYSimulateProcesanEnviosYConsultanStateStore() throws Exception {
        mvc.perform(get("/api/kafka/streams/simulate").param("scenario", "rafaga"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.processedCount").value(5));

        mvc.perform(
            post("/api/kafka/streams/simulate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"serviceType":"EXPRESS","status":"ENTREGADO","zone":"NORTE","weightKg":14.0,"packagesCount":2,"price":19000.0}
                    """)
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mvc.perform(get("/api/kafka/streams/state"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.applicationId").value("rutaexpress-streams-processor"))
            .andExpect(jsonPath("$.inputTopic").value("shipments.events"));
    }

    @Test
    void tutorialPartitionerAlternaParticionesSinKeyYFijaParticionConKey() {
        TutorialPartitioner partitioner = new TutorialPartitioner();
        Node[] nodes = new Node[]{new Node(1, "k1", 9092)};
        String topic = "tutorial-particiones";
        List<PartitionInfo> partitions = List.of(
            new PartitionInfo(topic, 0, nodes[0], nodes, nodes),
            new PartitionInfo(topic, 1, nodes[0], nodes, nodes),
            new PartitionInfo(topic, 2, nodes[0], nodes, nodes)
        );
        Cluster cluster = new Cluster("test", List.of(nodes), partitions, Set.of(), Set.of());

        // Sin key: Round Robin en orden 0, 1, 2, 0...
        int p0 = partitioner.partition(topic, null, null, "m1", null, cluster);
        int p1 = partitioner.partition(topic, null, null, "m2", null, cluster);
        int p2 = partitioner.partition(topic, null, null, "m3", null, cluster);
        int p3 = partitioner.partition(topic, null, null, "m4", null, cluster);

        assertThat(p0).isEqualTo(0);
        assertThat(p1).isEqualTo(1);
        assertThat(p2).isEqualTo(2);
        assertThat(p3).isEqualTo(0);

        // Con key: Siempre la misma partición para la misma clave
        byte[] keyBytes = "orden-555".getBytes(StandardCharsets.UTF_8);
        int kp1 = partitioner.partition(topic, "orden-555", keyBytes, "Paso1", null, cluster);
        int kp2 = partitioner.partition(topic, "orden-555", keyBytes, "Paso2", null, cluster);
        int kp3 = partitioner.partition(topic, "orden-555", keyBytes, "Paso3", null, cluster);

        assertThat(kp1).isEqualTo(kp2);
        assertThat(kp2).isEqualTo(kp3);
    }
}
