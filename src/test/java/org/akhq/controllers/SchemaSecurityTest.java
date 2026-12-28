package org.akhq.controllers;

import io.micronaut.core.type.Argument;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.akhq.AbstractTest;
import org.akhq.KafkaTestCluster;
import org.akhq.models.Schema;
import org.akhq.repositories.SchemaRegistryRepositoryTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * pattern-user has every SCHEMA permission, except on the subjects starting with "secret-"
 */
class SchemaSecurityTest extends AbstractTest {
    private static final String CLUSTER_URL = "/api/" + KafkaTestCluster.CLUSTER_ID;
    private static final String BASE_URL = CLUSTER_URL + "/schema";
    private static final String VISIBLE = "visible-value";
    private static final String SECRET = "secret-value";

    private int sharedId;
    private int secretId;

    @BeforeEach
    void createSubjects() {
        deleteSubjects();
        retrieve(HttpRequest.POST(BASE_URL, schema(SECRET, SchemaRegistryRepositoryTest.SCHEMA_1_V1)), Schema.class);
        sharedId = retrieve(HttpRequest.POST(BASE_URL, schema(VISIBLE, SchemaRegistryRepositoryTest.SCHEMA_1_V1)), Schema.class).getId();
        secretId = retrieve(HttpRequest.POST(BASE_URL + "/" + SECRET, schema(SECRET, SchemaRegistryRepositoryTest.SCHEMA_1_V2)), Schema.class).getId();
    }

    @AfterEach
    void deleteSubjects() {
        for (String subject : List.of(VISIBLE, SECRET)) {
            try {
                exchange(HttpRequest.DELETE(BASE_URL + "/" + subject));
            } catch (HttpClientResponseException ignored) {
            }
        }
    }

    @Test
    void listsOnlyMatchingSubjects() {
        List<String> subjects = client.toBlocking().retrieve(
            asPatternUser(HttpRequest.GET(CLUSTER_URL + "/schemas")), Argument.listOf(String.class)
        );
        assertTrue(subjects.contains(VISIBLE));
        assertFalse(subjects.contains(SECRET));

        String topicSchemas = client.toBlocking().retrieve(asPatternUser(HttpRequest.GET(BASE_URL + "/topic/visible")));
        assertTrue(topicSchemas.contains(VISIBLE));
        assertFalse(topicSchemas.contains(SECRET));
    }

    @Test
    void findsOnlyMatchingSubjectsById() {
        Schema shared = client.toBlocking().retrieve(
            asPatternUser(HttpRequest.GET(BASE_URL + "/id/" + sharedId + "?topic=secret")), Schema.class
        );
        assertEquals(VISIBLE, shared.getSubject());
        assertEquals(HttpStatus.NOT_FOUND, errorStatus(HttpRequest.GET(BASE_URL + "/id/" + secretId)));
    }

    @Test
    void createRequiresMatchingSubject() {
        assertEquals(HttpStatus.FORBIDDEN, errorStatus(
            HttpRequest.POST(BASE_URL, schema("secret-new-value", SchemaRegistryRepositoryTest.SCHEMA_1_V1))
        ));
    }

    @Test
    void deniesDoubleEncodedForbiddenSubject() {
        String url = BASE_URL + "/%2573ecret-value";
        Schema update = schema(SECRET, SchemaRegistryRepositoryTest.SCHEMA_1_V1);
        assertAll(
            () -> assertEquals(HttpStatus.FORBIDDEN, errorStatus(HttpRequest.GET(url))),
            () -> assertEquals(HttpStatus.FORBIDDEN, errorStatus(HttpRequest.GET(url + "/version"))),
            () -> assertEquals(HttpStatus.FORBIDDEN, errorStatus(HttpRequest.POST(url, update))),
            () -> assertEquals(HttpStatus.FORBIDDEN, errorStatus(HttpRequest.DELETE(url + "/version/1"))),
            () -> assertEquals(HttpStatus.FORBIDDEN, errorStatus(HttpRequest.DELETE(url)))
        );
        assertEquals(2, retrieveList(HttpRequest.GET(BASE_URL + "/" + SECRET + "/version"), Schema.class).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"special/slash-value", "special+plus-value", "special%25percent-value", "special space-value"})
    void supportsSubjectsWithReservedCharacters(String subject) {
        // Encoded twice, like in the UI
        String url = BASE_URL + "/" + encode(encode(subject));
        Schema schema = schema(subject, SchemaRegistryRepositoryTest.SCHEMA_1_V1);
        retrieve(HttpRequest.POST(BASE_URL, schema), Schema.class);

        try {
            assertEquals(subject, retrieve(HttpRequest.GET(url), Schema.class).getSubject());
            assertEquals(subject, retrieve(HttpRequest.POST(url, schema), Schema.class).getSubject());
            assertEquals(1, retrieveList(HttpRequest.GET(url + "/version"), Schema.class).size());
        } finally {
            exchange(HttpRequest.DELETE(url));
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private HttpStatus errorStatus(MutableHttpRequest<?> request) {
        return assertThrows(
            HttpClientResponseException.class,
            () -> client.toBlocking().exchange(asPatternUser(request))
        ).getStatus();
    }

    private static <T> MutableHttpRequest<T> asPatternUser(MutableHttpRequest<T> request) {
        return request.basicAuth("pattern-user", "pass");
    }

    private static Schema schema(String subject, org.apache.avro.Schema schema) {
        return new Schema(subject, schema, Schema.Config.CompatibilityLevelConfig.NONE);
    }
}
