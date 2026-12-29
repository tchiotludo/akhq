package org.akhq.controllers;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.akhq.AbstractTest;
import org.akhq.KafkaTestCluster;
import org.akhq.models.AccessControl;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AclsSecurityTest extends AbstractTest {
    private static final String BASE_URL = "/api/" + KafkaTestCluster.CLUSTER_ID + "/acls/";

    @Test
    void principalMustMatchGroupPatterns() {
        // pattern-user has ACL READ on user:toto only
        AccessControl allowed = client.toBlocking().retrieve(
            HttpRequest.GET(BASE_URL + AccessControl.encodePrincipal("user:toto")).basicAuth("pattern-user", "pass"),
            AccessControl.class
        );
        assertEquals("user:toto", allowed.getPrincipal());

        HttpClientResponseException denied = assertThrows(
            HttpClientResponseException.class,
            () -> client.toBlocking().exchange(
                HttpRequest.GET(BASE_URL + AccessControl.encodePrincipal("user:tata")).basicAuth("pattern-user", "pass")
            )
        );
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatus());
    }
}
