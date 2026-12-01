package org.akhq.controllers;

import com.google.common.collect.ImmutableMap;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.akhq.AbstractTest;
import org.akhq.KafkaTestCluster;
import org.akhq.models.Record;
import org.akhq.utils.ResultNextList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TopicCopySecurityTest extends AbstractTest {
    private static final String BASE_URL = "/api/" + KafkaTestCluster.CLUSTER_ID + "/topic";
    // copy-user has TOPIC_DATA CREATE on this topic but no TOPIC_DATA READ
    private static final String SRC = KafkaTestCluster.TOPIC_RANDOM;
    private static final String DST = "copy-dst-security";
    private static final String COPY_URL = BASE_URL + "/" + SRC + "/copy/" + KafkaTestCluster.CLUSTER_ID + "/topic/" + DST;
    private static final List<Map<String, Object>> OFFSETS = List.of(Map.of("partition", 0, "offset", 0));

    @AfterAll
    void deleteDestination() {
        try {
            exchange(HttpRequest.DELETE(BASE_URL + "/" + DST));
        } catch (HttpClientResponseException ignored) {
            // topic was never created
        }
    }

    @Test
    void copyRequiresReadOnSourceTopic() {
        retrieve(HttpRequest.POST(BASE_URL, ImmutableMap.of(
            "name", DST,
            "partition", 3,
            "configs", ImmutableMap.of("retention.ms", "86400000")
        )), String.class);

        HttpClientResponseException readDenied = assertThrows(
            HttpClientResponseException.class,
            () -> client.toBlocking().exchange(HttpRequest.GET(BASE_URL + "/" + SRC + "/data").basicAuth("copy-user", "pass"))
        );
        assertEquals(HttpStatus.FORBIDDEN, readDenied.getStatus());

        HttpClientResponseException copyDenied = assertThrows(
            HttpClientResponseException.class,
            () -> client.toBlocking().exchange(HttpRequest.POST(COPY_URL, OFFSETS).basicAuth("copy-user", "pass"))
        );
        assertEquals(HttpStatus.FORBIDDEN, copyDenied.getStatus());

        ResultNextList<Record> destination = retrieveNextList(HttpRequest.GET(BASE_URL + "/" + DST + "/data"), Record.class);
        assertEquals(0, destination.getSize());

        // admin can read the source, so the same copy goes through
        Map<?, ?> result = retrieve(HttpRequest.POST(COPY_URL, OFFSETS), Map.class);
        assertTrue((Integer) result.get("records") > 0);
    }
}
