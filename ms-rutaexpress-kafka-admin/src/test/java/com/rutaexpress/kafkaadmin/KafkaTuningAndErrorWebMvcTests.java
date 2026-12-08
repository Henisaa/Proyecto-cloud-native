package com.rutaexpress.kafkaadmin;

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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({KafkaController.class, LoadTestController.class})
@Import({SeguridadConfig.class, KafkaStreamsService.class, KafkaErrorHandlingService.class, SlowConsumer.class})
class KafkaTuningAndErrorWebMvcTests {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private KafkaTemplate<String, String> kafkaTemplate;

    @MockitoBean
    private KafkaTutorialConsumer consumer;

    @MockitoBean
    private JwtDecoder decoder;

    @Test
    @WithMockUser(roles = {"ADMIN"})
    void endpointsDeLoadTestYManejoDeErroresRespondenCorrectamenteViaHttp() throws Exception {
        mvc.perform(get("/api/test/health"))
            .andExpect(status().isOk());

        mvc.perform(get("/api/test/start").param("count", "5"))
            .andExpect(status().isOk());

        mvc.perform(get("/api/test/start").param("count", "4").param("topic", "tutorial-particiones"))
            .andExpect(status().isOk());

        mvc.perform(get("/api/test/start").param("count", "4").param("topic", "topico-invalido"))
            .andExpect(status().isBadRequest());

        mvc.perform(post("/api/test/start").param("count", "3"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.topic").value("sensor-topic"))
            .andExpect(jsonPath("$.lastCount").value(3));

        mvc.perform(post("/api/test/sustained").param("messagesPerSecond", "2").param("seconds", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sustainedLoad.summary").exists());

        mvc.perform(get("/api/test/status"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.producerTuning['compression.type']").value("snappy"))
            .andExpect(jsonPath("$.producerTuning['buffer.memory']").value("64 MB (67108864 bytes)"))
            .andExpect(jsonPath("$.brokerRetention['num.network.threads']").value(8))
            .andExpect(jsonPath("$.brokerRetention['num.io.threads']").value(8));

        mvc.perform(post("/api/kafka/errors/simulate").param("scenario", "error-definitivo-dlt"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.result.status").value("SENT_TO_DLT"));

        mvc.perform(get("/api/kafka/errors/state"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalSentToDlt").value(1));

        mvc.perform(get("/api/kafka/dlt"))
            .andExpect(status().isOk());

        mvc.perform(post("/api/kafka/dlt/reprocess"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.reprocessedCount").value(1));

        mvc.perform(
            post("/api/kafka/errors/simulate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"scenario":"valido","messageId":"http-msg-1","orderId":"ORD-HTTP-1"}
                    """)
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.result.status").value("PROCESSED"));

        mvc.perform(post("/api/kafka/tuning/init"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }
}
