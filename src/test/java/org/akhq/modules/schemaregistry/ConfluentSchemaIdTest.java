package org.akhq.modules.schemaregistry;

import io.confluent.kafka.schemaregistry.avro.AvroSchema;
import io.confluent.kafka.schemaregistry.client.MockSchemaRegistryClient;
import io.confluent.kafka.schemaregistry.json.JsonSchema;
import io.confluent.kafka.schemaregistry.protobuf.ProtobufSchema;
import io.confluent.kafka.serializers.schema.id.SchemaId;
import org.akhq.configs.SchemaRegistryType;
import org.akhq.models.Record;
import org.akhq.models.Topic;
import org.akhq.repositories.AvroWireFormatConverter;
import org.akhq.utils.AvroToJsonSerializer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.akhq.configs.SchemaRegistryType.CONFLUENT;
import static org.junit.jupiter.api.Assertions.*;

class ConfluentSchemaIdTest {
    private static final String TOPIC = "events";
    private final MockSchemaRegistryClient client = new MockSchemaRegistryClient();
    private final Headers headers = new RecordHeaders();

    @Test
    void keyAndValueUseTheirOwnGuidAndPreserveOtherHeaders() throws Exception {
        var keySchema = new AvroSchema("\"string\"");
        var valueSchema = new JsonSchema("{\"type\":\"object\",\"title\":\"Event\"}");
        int keyId = client.register("events-key", keySchema);
        int valueId = client.register("events-value", valueSchema);
        String keyGuid = client.getGuid("events-key", keySchema);
        String valueGuid = client.getGuid("events-value", valueSchema);
        headers.add("trace", "abc".getBytes(UTF_8));
        byte[] key = AvroSerializer.newInstance(keyId, keySchema, CONFLUENT)
            .serializeWithHeader(TOPIC, true, headers, keyGuid, "\"one\"");
        byte[] value = JsonSchemaSerializer.newInstance(valueId, valueSchema, CONFLUENT)
            .serializeWithHeader(TOPIC, false, headers, valueGuid, "{\"id\":1}");

        assertArrayEquals(new byte[]{6, 'o', 'n', 'e'}, key);
        assertArrayEquals("{\"id\":1}".getBytes(UTF_8), value);
        assertEquals(17, headers.lastHeader(SchemaId.KEY_SCHEMA_ID_HEADER).value().length);
        Record record = read(key, value);
        assertEquals(keyGuid, record.getKeySchemaId());
        assertEquals(valueGuid, record.getValueSchemaId());
        assertEquals("Event", record.getValueSubject());
        assertEquals(List.of("abc", keyGuid, valueGuid), record.getHeadersValues());
        assertEquals("one", record.getKey());
        assertEquals("{\"id\":1}", record.getValue());
        assertTrue(record.getExceptions().isEmpty());
    }

    @Test
    void protobufIndexesMoveWithGuidAndKeyKeepsItsPrefix() throws Exception {
        var keySchema = new JsonSchema("{\"type\":\"object\"}");
        var valueSchema = new ProtobufSchema("syntax = \"proto3\"; message Event { string name = 1; }");
        int keyId = client.register("events-key", keySchema);
        int valueId = client.register("events-value", valueSchema);
        String guid = client.getGuid("events-value", valueSchema);
        byte[] key = JsonSchemaSerializer.newInstance(keyId, keySchema, CONFLUENT).serialize("{\"id\":1}");
        var serializer = ProtobufSerializer.newInstance(valueId, valueSchema, CONFLUENT);
        String json = "{\"name\":\"abc\"}";
        byte[] value = serializer.serializeWithHeader(TOPIC, false, headers, guid, json);

        byte[] header = headers.lastHeader(SchemaId.VALUE_SCHEMA_ID_HEADER).value();
        assertEquals(18, header.length);
        assertEquals(0, header[17]);
        assertArrayEquals(new byte[]{10, 3, 'a', 'b', 'c'}, value);
        assertArrayEquals(ByteBuffer.allocate(6 + value.length).put((byte) 0).putInt(valueId)
            .put((byte) 0).put(value).array(), serializer.serialize(json));
        Record record = read(key, value);
        assertEquals(String.valueOf(keyId), record.getKeySchemaId());
        assertEquals(guid, record.getValueSchemaId());
        assertEquals("{\"id\":1}", record.getKey());
        assertEquals(json, record.getValue());
        assertTrue(record.getExceptions().isEmpty());
    }

    @Test
    void lastHeaderWinsEvenWhenPayloadLooksLikeAPrefix() throws Exception {
        var schema = new AvroSchema("""
            {"type":"record","name":"Hash","fields":[
              {"name":"first","type":"int"},{"name":"second","type":"int"},
              {"name":"third","type":"int"},{"name":"fourth","type":"int"},{"name":"last","type":"int"}
            ]}
            """);
        client.register("events-key", schema);
        String guid = client.getGuid("events-key", schema);
        headers.add(SchemaId.KEY_SCHEMA_ID_HEADER, new SchemaId("AVRO", null, UUID.randomUUID()).guidToBytes());
        headers.add(SchemaId.KEY_SCHEMA_ID_HEADER, new SchemaId("AVRO", null, guid).guidToBytes());
        headers.add(SchemaId.VALUE_SCHEMA_ID_HEADER, new SchemaId("AVRO", null, guid).guidToBytes());

        Record record = read(new byte[]{0, 0, 0, 0, 2}, null);
        assertEquals(guid, record.getKeySchemaId());
        assertEquals("Hash", record.getKeySubject());
        assertTrue(record.getKey().contains("\"last\":1"));
        assertNull(record.getValueSchemaId());
        assertNull(record.getValue());
    }

    @Test
    void malformedAndNullHeadersDoNotHideLegacyOrPlainData() throws Exception {
        var schema = new AvroSchema("\"string\"");
        int id = client.register("events-value", schema);
        headers.add(SchemaId.KEY_SCHEMA_ID_HEADER, null);
        headers.add(SchemaId.VALUE_SCHEMA_ID_HEADER, "bad".getBytes(UTF_8));
        byte[] value = AvroSerializer.newInstance(id, schema, CONFLUENT).serialize("\"legacy\"");
        Record record = read("plain".getBytes(UTF_8), value);
        assertNull(record.getKeySchemaId());
        assertEquals("plain", record.getKey());
        assertEquals(String.valueOf(id), record.getValueSchemaId());
        assertEquals("legacy", record.getValue());
        assertEquals(List.of("null", "bad"), record.getHeadersValues());
        assertTrue(record.getExceptions().isEmpty());
    }

    @Test
    void confluentHeaderTakesPrecedenceOverSpringContentType() throws Exception {
        var schema = new AvroSchema("\"string\"");
        int id = client.register("events-value", schema);
        String guid = client.getGuid("events-value", schema);
        headers.add("contentType", "application/vnd.events-value.v1+avro".getBytes(UTF_8));
        byte[] value = AvroSerializer.newInstance(id, schema, CONFLUENT)
            .serializeWithHeader(TOPIC, false, headers, guid, "\"hello\"");
        assertEquals("hello", read(null, value).getValue());
    }

    @Test
    void tibcoStillUsesItsOwnMagicByteAndRejectsGuidHeaders() {
        var serializer = AvroSerializer.newInstance(8, new AvroSchema("\"string\""), SchemaRegistryType.TIBCO);
        assertArrayEquals(new byte[]{(byte) 0x80, 0, 0, 0, 8, 2, 'a'}, serializer.serialize("\"a\""));
        assertThrows(IllegalArgumentException.class,
            () -> serializer.serializeWithHeader(TOPIC, false, headers, UUID.randomUUID().toString(), "\"a\""));
    }

    private Record read(byte[] key, byte[] value) {
        var raw = new ConsumerRecord<>(TOPIC, 0, 0, key, value);
        headers.forEach(raw.headers()::add);
        Topic topic = new Topic();
        topic.setName(TOPIC);
        return new Record(client, raw, CONFLUENT,
            SchemaDeserializers.confluent(client, "mock://registry", true),
            SchemaDeserializers.confluent(client, "mock://registry", false),
            new AvroToJsonSerializer(null), null, null,
            new AvroWireFormatConverter().convertValueToWireFormat(raw, client, CONFLUENT), topic, null);
    }
}
