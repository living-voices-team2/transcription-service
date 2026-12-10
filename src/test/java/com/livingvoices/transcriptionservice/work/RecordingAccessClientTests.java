package com.livingvoices.transcriptionservice.work;

import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class RecordingAccessClientTests {

    private HttpServer server;
    private RecordingAccessClient client;
    private Jwt jwt;

    private final AtomicInteger responseStatus =
            new AtomicInteger(200);

    private final AtomicReference<String> authorization =
            new AtomicReference<>();

    @BeforeEach
    void setup() throws Exception {

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/recordings/301", exchange -> {

            authorization.set(
                    exchange.getRequestHeaders()
                            .getFirst("Authorization"));

            exchange.sendResponseHeaders(
                    responseStatus.get(), -1);

            exchange.close();
        });

        server.start();

        client = new RecordingAccessClient(
                "http://127.0.0.1:" + server.getAddress().getPort());

        jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .claim("sub", "alice")
                .claim("preferred_username", "alice")
                .build();
    }

    @AfterEach
    void cleanup() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void authorizedRecordingCanBeAccessed() {
        assertTrue(client.canAccess(301L, jwt));

        assertEquals("Bearer test-token",
                authorization.get());
    }

    @Test
    void revokedConsentDeniesPreviouslyAuthorizedUser() {

        assertTrue(client.canAccess(301L, jwt));

        responseStatus.set(403);

        assertFalse(client.canAccess(301L, jwt));
    }

    @Test
    void missingRecordingDeniesAccess() {

        responseStatus.set(404);

        assertFalse(client.canAccess(301L, jwt));
    }

    @Test
    void unauthorizedTokenDeniesAccess() {

        responseStatus.set(401);

        assertFalse(client.canAccess(301L, jwt));
    }

    @Test
    void unavailableRecordingServiceFailsClosed() {

        responseStatus.set(503);

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> client.canAccess(301L, jwt));

        assertEquals(503,
                exception.getStatusCode().value());
    }

    @Test
    void recordingAccessRecoversWhenServiceRecovers() {

        responseStatus.set(503);

        assertThrows(
                ResponseStatusException.class,
                () -> client.canAccess(301L, jwt));

        responseStatus.set(200);

        assertTrue(client.canAccess(301L, jwt));
    }
}
