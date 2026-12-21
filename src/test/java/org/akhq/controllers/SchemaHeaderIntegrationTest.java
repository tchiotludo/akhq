package org.akhq.controllers;

import io.micronaut.http.HttpRequest;
import jakarta.inject.Inject;
import org.akhq.AbstractTest;
import org.akhq.models.KeyValue;
import org.akhq.models.Record;
import org.akhq.models.Schema;
import org.akhq.models.Topic;
import org.akhq.repositories.SchemaRegistryRepository;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.akhq.KafkaTestCluster.CLUSTER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class SchemaHeaderIntegrationTest extends AbstractTest {
    @Inject
    private SchemaRegistryRepository registry;

    @Test
    void producesAndReadsBothFormatsOnTheSameTopic() throws Exception {
        String topic = "schema-headers-" + UUID.randomUUID();
        String topicUrl = "/api/" + CLUSTER_ID + "/topic";
        String dataUrl = topicUrl + "/" + topic + "/data";
        retrieve(HttpRequest.POST(topicUrl, Map.of(
            "name", topic, "partition", 1, "configs", Map.of("cleanup.policy", "delete")
        )), Topic.class);
        try {
            Schema key = registry.register(CLUSTER_ID, topic + "-key", "AVRO", """
                {"type":"record","name":"EventKey","fields":[{"name":"id","type":"int"}]}
                """, List.of());
            Schema value = registry.register(CLUSTER_ID, topic + "-value", "PROTOBUF",
                "syntax = \"proto3\"; message Event { string name = 1; }", List.of());
            Map<String, Object> body = new HashMap<>(Map.of(
                "keySchema", key.getSubject(), "valueSchema", value.getSubject(),
                "key", "{\"id\":42}", "value", "{\"name\":\"sample\"}",
                "headers", List.of(new KeyValue<>("trace", "abc")), "multiMessage", false
            ));

            Record legacy = sendAndRead(dataUrl, body);
            assertEquals(key.getId().toString(), legacy.getKeySchemaId());
            assertEquals(value.getId().toString(), legacy.getValueSchemaId());
            assertEquals(List.of("abc"), legacy.getHeadersValues());

            body.put("schemaIdLocation", "HEADER");
            Record header = sendAndRead(dataUrl, body);
            assertNotEquals(key.getGuid(), value.getGuid());
            assertEquals(key.getGuid(), header.getKeySchemaId());
            assertEquals(value.getGuid(), header.getValueSchemaId());
            assertEquals(List.of("trace", "__key_schema_id", "__value_schema_id"), header.getHeadersKeySet());
            assertEquals(List.of("abc", key.getGuid(), value.getGuid()), header.getHeadersValues());

            String schemaUrl = "/api/" + CLUSTER_ID + "/schema/id/" + header.getValueSchemaId() + "?topic=" + topic;
            assertEquals(value.getSubject(), retrieve(HttpRequest.GET(schemaUrl), Schema.class).getSubject());
        } finally {
            for (String subject : List.of(topic + "-key", topic + "-value")) {
                if (registry.exist(CLUSTER_ID, subject)) {
                    registry.delete(CLUSTER_ID, subject);
                }
            }
            exchange(HttpRequest.DELETE(topicUrl + "/" + topic));
        }
    }

    private Record sendAndRead(String url, Map<String, Object> body) {
        Record sent = retrieveList(HttpRequest.POST(url, body), Record.class).getFirst();
        String path = url + "/record/" + sent.getPartition() + "/" + sent.getOffset();
        Record read = retrieveNextList(HttpRequest.GET(path), Record.class).getResults().getFirst();
        assertEquals(sent.getOffset(), read.getOffset());
        assertEquals(body.get("key"), read.getKey());
        assertEquals(body.get("value"), read.getValue());
        return read;
    }
}
