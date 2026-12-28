package org.akhq.controllers;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.akhq.AbstractTest;
import org.akhq.KafkaTestCluster;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GroupOffsetsSecurityTest extends AbstractTest {
    private static final String BASE_URL = "/api/" + KafkaTestCluster.CLUSTER_ID + "/group";
    private static final String GROUP_URL = BASE_URL + "/consumer-0";
    private static final String OFFSETS_URL = GROUP_URL + "/offsets";
    private static final String TOPICS_URL = BASE_URL + "/topics?topics=";

    @Test
    void updateOffsetsRequiresReadOnTopic() {
        // group-user has CONSUMER_GROUP UPDATE_OFFSET but no TOPIC READ
        HttpClientResponseException denied = assertThrows(
            HttpClientResponseException.class,
            () -> client.toBlocking().exchange(
                HttpRequest.POST(OFFSETS_URL, List.of(Map.of("topic", KafkaTestCluster.TOPIC_RANDOM, "partition", 0, "offset", 0)))
                    .basicAuth("group-user", "pass")
            )
        );
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatus());
    }

    @Test
    void deleteOffsetsRequiresReadOnTopic() {
        // group-user has CONSUMER_GROUP DELETE_OFFSET but no TOPIC READ
        HttpClientResponseException denied = assertThrows(
            HttpClientResponseException.class,
            () -> client.toBlocking().exchange(
                HttpRequest.DELETE(GROUP_URL + "/topic/" + KafkaTestCluster.TOPIC_RANDOM).basicAuth("group-user", "pass")
            )
        );
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatus());
    }

    @Test
    void groupsByTopicsRequiresReadOnEveryTopic() {
        // pattern-user has CONSUMER_GROUP READ but TOPIC READ on the random topic only
        assertEquals(HttpStatus.OK, client.toBlocking().exchange(
            HttpRequest.GET(TOPICS_URL + KafkaTestCluster.TOPIC_RANDOM).basicAuth("pattern-user", "pass")
        ).getStatus());

        HttpClientResponseException denied = assertThrows(
            HttpClientResponseException.class,
            () -> client.toBlocking().exchange(
                HttpRequest.GET(TOPICS_URL + KafkaTestCluster.TOPIC_RANDOM + "," + KafkaTestCluster.TOPIC_COMPACTED)
                    .basicAuth("pattern-user", "pass")
            )
        );
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatus());
    }
}
