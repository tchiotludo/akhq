package org.akhq.controllers;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.akhq.AbstractTest;
import org.akhq.KafkaTestCluster;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KsqlDbSecurityTest extends AbstractTest {
    private static final String BASE_URL = "/api/" + KafkaTestCluster.CLUSTER_ID + "/ksqldb/ksqldb";

    static Stream<MutableHttpRequest<?>> requests() {
        return Stream.of(
            HttpRequest.GET(BASE_URL + "/info"),
            HttpRequest.GET(BASE_URL + "/streams"),
            HttpRequest.GET(BASE_URL + "/tables"),
            HttpRequest.GET(BASE_URL + "/queries"),
            HttpRequest.PUT(BASE_URL + "/queries/pull", Map.of(
                "sql", "SELECT * FROM ORDERS LIMIT 5;",
                "properties", Map.of("auto.offset.reset", "earliest")
            )),
            HttpRequest.PUT(BASE_URL + "/execute", Map.of("sql", "SHOW STREAMS;"))
        );
    }

    @ParameterizedTest
    @MethodSource("requests")
    void deniesServersOutsideGroupPatterns(MutableHttpRequest<?> request) {
        // pattern-user has KSQLDB READ and EXECUTE, but on another ksqlDB server
        HttpClientResponseException denied = assertThrows(
            HttpClientResponseException.class,
            () -> client.toBlocking().exchange(request.basicAuth("pattern-user", "pass"))
        );
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatus());
    }
}
