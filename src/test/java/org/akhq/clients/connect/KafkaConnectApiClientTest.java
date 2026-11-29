package org.akhq.clients.connect;

import com.sun.net.httpserver.HttpServer;
import org.akhq.clients.connect.error.ConnectConflictException;
import org.akhq.clients.connect.error.ConnectRebalanceException;
import org.akhq.clients.connect.error.ConnectRestException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Error mapping for responses that the test Kafka Connect cluster can't produce on demand.
 */
class KafkaConnectApiClientTest {
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void rebalanceExpectedThrowsRebalanceException() {
        String body = "{\"error_code\":500,\"message\":\"Request cannot be completed because a rebalance is expected\"}";
        respond(500, body);

        ConnectRebalanceException e = assertThrows(ConnectRebalanceException.class, () -> client().getConnector("connector"));
        assertEquals(500, e.getStatusCode());
        assertEquals("Kafka Connect returned HTTP 500: " + body, e.getMessage());
    }

    @Test
    void otherServerErrorThrowsRestException() {
        String body = "{\"error_code\":500,\"message\":\"Unexpected error\"}";
        respond(500, body);

        ConnectRestException e = assertThrows(ConnectRestException.class, () -> client().getConnector("connector"));
        assertEquals(ConnectRestException.class, e.getClass());
        assertEquals(500, e.getStatusCode());
        assertEquals("Kafka Connect returned HTTP 500: " + body, e.getMessage());
    }

    @Test
    void conflictMentioningRebalanceStaysConflict() {
        respond(409, "{\"error_code\":409,\"message\":\"Cannot complete request because a rebalance is expected\"}");

        assertThrows(ConnectConflictException.class, () -> client().getConnector("connector"));
    }

    private KafkaConnectApiClient client() {
        return KafkaConnectApiClient.builder("http://localhost:" + server.getAddress().getPort()).build();
    }

    private void respond(int status, String body) {
        server.createContext("/", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
    }
}
