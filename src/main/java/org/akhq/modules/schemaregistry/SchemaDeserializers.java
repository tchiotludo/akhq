package org.akhq.modules.schemaregistry;

import com.fasterxml.jackson.databind.JsonNode;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;
import io.confluent.kafka.serializers.KafkaAvroDeserializer;
import io.confluent.kafka.serializers.json.KafkaJsonSchemaDeserializer;
import io.confluent.kafka.serializers.json.KafkaJsonSchemaDeserializerConfig;
import io.confluent.kafka.serializers.protobuf.KafkaProtobufDeserializer;
import org.apache.kafka.common.serialization.Deserializer;

import java.util.Map;

import static io.confluent.kafka.serializers.AbstractKafkaSchemaSerDeConfig.SCHEMA_REGISTRY_URL_CONFIG;

public record SchemaDeserializers(Deserializer<?> avro, Deserializer<?> json, Deserializer<?> protobuf) {
    public static SchemaDeserializers confluent(SchemaRegistryClient client, String url, boolean isKey) {
        var avro = new KafkaAvroDeserializer(client);
        var json = new KafkaJsonSchemaDeserializer<>(client);
        var protobuf = new KafkaProtobufDeserializer<>(client);
        // Confluent selects the schema header from the side configured on the deserializer.
        if (url != null) {
            String jsonType = isKey ? KafkaJsonSchemaDeserializerConfig.JSON_KEY_TYPE
                : KafkaJsonSchemaDeserializerConfig.JSON_VALUE_TYPE;
            var config = Map.of(SCHEMA_REGISTRY_URL_CONFIG, url, jsonType, JsonNode.class);
            avro.configure(config, isKey);
            json.configure(config, isKey);
            protobuf.configure(config, isKey);
        }
        return new SchemaDeserializers(avro, json, protobuf);
    }
}
