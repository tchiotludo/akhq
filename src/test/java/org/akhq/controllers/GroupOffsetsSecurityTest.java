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
    private static final String OFFSETS_URL = "/api/" + KafkaTestCluster.CLUSTER_ID + "/group/" + "consumer-0" + "/offsets";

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
}
