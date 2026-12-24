package com.nexora.ingestion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.support.RedisKafkaContainers;
import com.nexora.support.RedisKafkaTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

/** Import jobs handed out by a real Kafka: messages that come twice, get lost, or make no sense. */
@RedisKafkaTest
@WithUserDetails("admin@nexora.local")
class KafkaImportIT {

    /** Less than the grace time after which the worker takes a job without a message. */
    private static final Duration BY_KAFKA = Duration.ofMillis(RedisKafkaTest.KAFKA_GRACE_SECONDS * 1000L - 500);

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    @Autowired
    KafkaTemplate<String, String> template;

    @Autowired
    KafkaListenerEndpointRegistry listeners;

    @Autowired
    MeterRegistry meters;

    @BeforeEach
    void consumersAreConnected() {
        listeners.getListenerContainers().forEach(c -> await().atMost(Duration.ofSeconds(60))
                .until(() -> c.getAssignedPartitions() != null && c.getAssignedPartitions().size() == 3));
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("update sources set status = 'ACTIVE' where id = 2");
        await().until(() -> jdbc.queryForObject("select count(*) from ingestion_jobs where status in ('PENDING', 'RUNNING')", Integer.class) == 0);
        jdbc.update("delete from ingestion_jobs where file_name = 'kafka.csv'");
    }

    @Test
    void anUploadIsImportedThroughKafka() throws Exception {
        double run = messages("run");
        long job = upload();
        awaitEnd(job, BY_KAFKA);
        assertThat(messages("run")).isEqualTo(run + 1);
    }

    @Test
    void aMessageThatComesTwiceRunsTheJobOnce() throws Exception {
        long job = upload();
        awaitEnd(job, BY_KAFKA);
        String completed = jdbc.queryForObject("select completed_at::text from ingestion_jobs where id = ?", String.class, job);

        double skipped = messages("skipped");
        template.send(KafkaJobQueue.TOPIC, "2", String.valueOf(job)).get();
        await().until(() -> messages("skipped") == skipped + 1);
        assertThat(jdbc.queryForObject("select completed_at::text from ingestion_jobs where id = ?", String.class, job)).isEqualTo(completed);
    }

    @Test
    void aJobWhoseMessageWasLostIsFoundInTheTable() {
        long job = jdbc.queryForObject("insert into ingestion_jobs (source_id, status, file_name) values (2, 'PENDING', 'kafka.csv')"
                + " returning id", Long.class);
        jdbc.update("insert into ingestion_payloads (job_id, content) values (?, ?)", job, csv());
        awaitEnd(job, Duration.ofSeconds(30));
    }

    @Test
    void anUnreadableMessageDoesNotStopTheNextOnes() throws Exception {
        template.send(KafkaJobQueue.TOPIC, "2", "not a number").get();
        awaitEnd(upload(), BY_KAFKA);
    }

    @Test
    void aPausedSourceKeepsItsJobWaiting() throws Exception {
        double skipped = messages("skipped");
        long job = jdbc.queryForObject("insert into ingestion_jobs (source_id, status, file_name) values (2, 'PENDING', 'kafka.csv')"
                + " returning id", Long.class);
        jdbc.update("insert into ingestion_payloads (job_id, content) values (?, ?)", job, csv());
        jdbc.update("update sources set status = 'PAUSED' where id = 2");
        template.send(KafkaJobQueue.TOPIC, "2", String.valueOf(job)).get();
        await().until(() -> messages("skipped") == skipped + 1);
        assertThat(statusOf(job)).isEqualTo("PENDING");

        jdbc.update("update sources set status = 'ACTIVE' where id = 2");
        awaitEnd(job, Duration.ofSeconds(30));
    }

    @Test
    void whenKafkaStopsAnsweringUploadsAreImportedFromTheTable() throws Exception {
        RedisKafkaContainers.whilePaused(RedisKafkaContainers.KAFKA, () -> {
            long start = System.nanoTime();
            long job = upload();
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
            awaitEnd(job, Duration.ofSeconds(30));
        });
    }

    private long upload() throws Exception {
        String answer = mvc.perform(multipart("/api/v1/admin/ingestion-jobs")
                        .file(new MockMultipartFile("file", "kafka.csv", "text/csv", csv()))
                        .param("sourceId", "2").param("async", "true"))
                .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(answer).get("status").asString()).isEqualTo("PENDING");
        return json.readTree(answer).get("id").asLong();
    }

    /** One row that is refused, so that the seed's catalog stays as other tests expect it. */
    private static byte[] csv() {
        return ("external_id,store_name,title,brand,model,price,currency,availability,observed_at\n"
                + "KAFKA-1,Kafka Store,Annapoorna Mills Whole Wheat Atta,Annapoorna Mills,Whole Wheat Atta,abc,INR,IN_STOCK,2026-12-12T06:00:00Z\n").getBytes(StandardCharsets.UTF_8);
    }

    private void awaitEnd(long job, Duration limit) {
        await().atMost(limit).until(() -> statusOf(job).equals("FAILED"));
        assertThat(jdbc.queryForObject("select records_seen from ingestion_jobs where id = ?", Integer.class, job)).isEqualTo(1);
    }

    private String statusOf(long job) {
        return jdbc.queryForObject("select status from ingestion_jobs where id = ?", String.class, job);
    }

    private double messages(String result) {
        return meters.counter("nexora.ingestion.messages", "result", result).count();
    }
}
