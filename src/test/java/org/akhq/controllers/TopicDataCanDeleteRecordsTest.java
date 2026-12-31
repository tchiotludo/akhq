package org.akhq.controllers;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.annotation.MockBean;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.akhq.models.Topic;
import org.akhq.repositories.RecordRepository;
import org.akhq.repositories.TopicRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@MicronautTest(environments = "test")
@Property(name = "akhq.connections.local.properties.bootstrap.servers", value = "localhost:9092")
class TopicDataCanDeleteRecordsTest {
    @Inject
    @Client("/")
    HttpClient client;

    @Inject
    TopicRepository topicRepository;

    @MockBean(TopicRepository.class)
    TopicRepository topicRepository() {
        return mock(TopicRepository.class);
    }

    @MockBean(RecordRepository.class)
    RecordRepository recordRepository() {
        return mock(RecordRepository.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"data", "data/record/0/5"})
    void tellsTheUiThatTheRecordsCanBeDeleted(String path) throws Exception {
        Topic topic = mock(Topic.class);
        when(topic.canDeleteRecords(eq("local"), any())).thenReturn(true);
        when(topicRepository.findByName("local", "products")).thenReturn(topic);

        Map<?, ?> response = client.toBlocking()
            .retrieve(HttpRequest.GET("/api/local/topic/products/" + path).basicAuth("admin", "pass"), Map.class);

        assertEquals(true, response.get("canDeleteRecords"));
    }
}
