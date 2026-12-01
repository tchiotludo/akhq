package org.akhq.controllers;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.akhq.AbstractTest;
import org.akhq.KafkaTestCluster;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TopicGroupsSecurityTest extends AbstractTest {
    private static final String GROUPS_URL = "/api/" + KafkaTestCluster.CLUSTER_ID + "/topic/" + KafkaTestCluster.TOPIC_RANDOM + "/groups";

    @Test
    void groupsRequiresReadOnTopic() {
        // group-user has CONSUMER_GROUP READ but no TOPIC READ
        HttpClientResponseException denied = assertThrows(
            HttpClientResponseException.class,
            () -> client.toBlocking().exchange(HttpRequest.GET(GROUPS_URL).basicAuth("group-user", "pass"))
        );
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatus());

        assertEquals(HttpStatus.OK, client.toBlocking().exchange(HttpRequest.GET(GROUPS_URL).basicAuth("admin", "pass")).getStatus());
    }
}
