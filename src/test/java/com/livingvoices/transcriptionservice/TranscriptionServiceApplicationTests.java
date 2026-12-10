package com.livingvoices.transcriptionservice;

import com.livingvoices.transcriptionservice.event.RecordingEventHandler;
import com.livingvoices.transcriptionservice.event.RecordingRegistered;
import com.livingvoices.transcriptionservice.work.RecordingAccessClient;
import com.livingvoices.transcriptionservice.work.WorkRepository;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Testcontainers
@AutoConfigureMockMvc
class TranscriptionServiceApplicationTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @Container
    @ServiceConnection
    static RabbitMQContainer rabbitmq =
            new RabbitMQContainer("rabbitmq:4-management");

    @MockitoBean
    JwtDecoder jwtDecoder;

    @MockitoBean
    RecordingAccessClient accessClient;

    @Autowired
    WorkRepository repository;

    @Autowired
    RecordingEventHandler eventHandler;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void resetDatabase() {
        jdbc.sql("DELETE FROM transcription_work").update();
        jdbc.sql("DELETE FROM processed_event").update();

        when(accessClient.canAccess(anyLong(), any(Jwt.class)))
                .thenReturn(true);
    }

    @Test
    void contextLoads() {
    }

    @Test
    void recordingEventCreatesWorkOnlyOnce() {
        var event = new RecordingRegistered(
                UUID.randomUUID(), 101L);

        assertTrue(eventHandler.handle(event));
        assertFalse(eventHandler.handle(event));

        assertEquals(1, repository.findAvailable().size());
        assertEquals(101L,
                repository.findAvailable().getFirst().recordingId());
    }

    @Test
    void sameRecordingCannotCreateDuplicateWork() {
        assertTrue(repository.createForRecording(102L));
        assertFalse(repository.createForRecording(102L));

        assertEquals(1, repository.findAvailable().size());
    }

    @Test
    void transcriptionCanOnlyBeClaimedOnce() {
        repository.createForRecording(103L);
        Long id = repository.findAvailable().getFirst().id();

        assertTrue(repository.claimTranscription(id, "alice"));
        assertFalse(repository.claimTranscription(id, "bob"));

        assertEquals("alice",
                repository.findById(id).orElseThrow().transcriberId());
    }

    @Test
    void concurrentClaimsAllowOnlyOneWinner() throws Exception {
        repository.createForRecording(104L);
        Long id = repository.findAvailable().getFirst().id();

        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {

            var first = executor.submit(() -> {
                start.await();
                return repository.claimTranscription(id, "alice");
            });

            var second = executor.submit(() -> {
                start.await();
                return repository.claimTranscription(id, "bob");
            });

            start.countDown();

            boolean firstResult = first.get(10, TimeUnit.SECONDS);
            boolean secondResult = second.get(10, TimeUnit.SECONDS);

            assertNotEquals(firstResult, secondResult);
        }
    }

    @Test
    void translationRequiresCompletedTranscription() {
        repository.createForRecording(105L);
        Long id = repository.findAvailable().getFirst().id();

        assertFalse(repository.claimTranslation(id, "bob"));

        assertTrue(repository.claimTranscription(id, "alice"));

        assertFalse(repository.claimTranslation(id, "bob"));

        jdbc.sql("""
                UPDATE transcription_work
                SET transcribed_text = 'Example transcription',
                    date_transcribed = now()
                WHERE id = :id
                """)
                .param("id", id)
                .update();

        assertTrue(repository.claimTranslation(id, "bob"));
        assertFalse(repository.claimTranslation(id, "charlie"));
    }

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        mvc.perform(get("/work"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void incorrectRoleCannotClaimWork() throws Exception {
        repository.createForRecording(106L);
        Long id = repository.findAvailable().getFirst().id();

        mvc.perform(post("/work/{id}/claim", id)
                .with(jwt().jwt(token -> token
                        .claim("roles", List.of("learner"))
                        .claim("preferred_username", "alice")))
                .contentType("application/json")
                .content("""
                        {"type":"TRANSCRIPTION"}
                        """))
                .andExpect(status().isForbidden());
    }

    @Test
    void authorizedUserCanClaimWork() throws Exception {
        repository.createForRecording(107L);
        Long id = repository.findAvailable().getFirst().id();

        mvc.perform(post("/work/{id}/claim", id)
                .with(jwt().jwt(token -> token
                        .claim("roles", List.of("transcriber"))
                        .claim("preferred_username", "alice")))
                .contentType("application/json")
                .content("""
                        {"type":"TRANSCRIPTION"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.claimedBy").value("alice"));
    }

    @Test
    void duplicateClaimReturnsConflict() throws Exception {
        repository.createForRecording(108L);
        Long id = repository.findAvailable().getFirst().id();

        repository.claimTranscription(id, "alice");

        mvc.perform(post("/work/{id}/claim", id)
                .with(jwt().jwt(token -> token
                        .claim("roles", List.of("transcriber"))
                        .claim("preferred_username", "bob")))
                .contentType("application/json")
                .content("""
                        {"type":"TRANSCRIPTION"}
                        """))
                .andExpect(status().isConflict());
    }

    @Test
    void recordingAccessDenialPreventsClaim() throws Exception {
        repository.createForRecording(109L);
        Long id = repository.findAvailable().getFirst().id();

        when(accessClient.canAccess(eq(109L), any(Jwt.class)))
                .thenReturn(false);

        mvc.perform(post("/work/{id}/claim", id)
                .with(jwt().jwt(token -> token
                        .claim("roles", List.of("transcriber"))
                        .claim("preferred_username", "alice")))
                .contentType("application/json")
                .content("""
                        {"type":"TRANSCRIPTION"}
                        """))
                .andExpect(status().isForbidden());

        assertNull(repository.findById(id)
                .orElseThrow().transcriberId());
    }
}
