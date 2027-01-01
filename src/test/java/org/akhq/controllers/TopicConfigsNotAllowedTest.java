package org.akhq.controllers;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.annotation.MockBean;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.akhq.repositories.ConfigRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@MicronautTest(environments = "test")
@Property(name = "akhq.connections.local.properties.bootstrap.servers", value = "localhost:9092")
class TopicConfigsNotAllowedTest {
    @Inject
    @Client("/")
    HttpClient client;

    @Inject
    ConfigRepository configRepository;

    @MockBean(ConfigRepository.class)
    ConfigRepository configRepository() {
        return mock(ConfigRepository.class);
    }

    @Test
    void returnsNoConfigsWhenKafkaDoesNotAllowToDescribeThem() throws Exception {
        when(configRepository.findByTopic("local", "orders")).thenReturn(null);

        List<?> configs = client.toBlocking()
            .retrieve(HttpRequest.GET("/api/local/topic/orders/configs").basicAuth("admin", "pass"), List.class);

        assertEquals(List.of(), configs);
    }
}
