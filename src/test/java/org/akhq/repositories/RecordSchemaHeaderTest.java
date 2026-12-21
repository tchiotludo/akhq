package org.akhq.repositories;

import io.confluent.kafka.schemaregistry.json.JsonSchema;
import io.confluent.kafka.serializers.schema.id.SchemaId;
import org.akhq.configs.SchemaRegistryType;
import org.akhq.models.KeyValue;
import org.akhq.models.Schema;
import org.akhq.modules.AuditModule;
import org.akhq.modules.KafkaModule;
import org.akhq.modules.schemaregistry.JsonSchemaSerializer;
import org.akhq.modules.schemaregistry.RecordWithSchemaSerializerFactory;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.akhq.repositories.RecordRepository.SchemaIdLocation.HEADER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RecordSchemaHeaderTest {
    @Mock private KafkaModule kafka;
    @Mock private KafkaProducer<byte[], byte[]> producer;
    @Mock private SchemaRegistryRepository registry;
    @Mock private RecordWithSchemaSerializerFactory factory;
    @Mock private AuditModule audit;
    @InjectMocks private RecordRepository repository;
    @Captor private ArgumentCaptor<ProducerRecord<byte[], byte[]>> sent;

    private Schema register(String subject, int id) throws Exception {
        var parsed = new JsonSchema("{\"type\":\"object\",\"title\":\"" + subject + "\"}");
        var entity = new io.confluent.kafka.schemaregistry.client.rest.entities.Schema(subject, 1, id, parsed);
        Schema schema = new Schema(entity, parsed, new Schema.Config());
        when(registry.getLatestVersion("test", subject)).thenReturn(schema);
        when(factory.createSerializer("test", id))
            .thenReturn(JsonSchemaSerializer.newInstance(id, parsed, SchemaRegistryType.CONFLUENT));
        return schema;
    }

    @Test
    void defaultProductionKeepsThePrefixAndPlainKey() throws Exception {
        register("events-value", 11);
        when(kafka.getProducer("test")).thenReturn(producer);
        when(producer.send(any())).thenReturn(CompletableFuture.completedFuture(null));

        repository.produce("test", "events", Optional.of("{}"), List.of(), Optional.of("key"),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.of("events-value"));

        verify(producer).send(sent.capture());
        var record = sent.getValue();
        assertArrayEquals("key".getBytes(UTF_8), record.key());
        assertArrayEquals(new byte[]{0, 0, 0, 0, 11, '{', '}'}, record.value());
        assertEquals(0, record.headers().toArray().length);
    }

    @Test
    void rejectsManualSchemaHeaderBeforeSending() {
        var headers = List.of(new KeyValue<>(SchemaId.VALUE_SCHEMA_ID_HEADER, "text"));
        assertThrows(IllegalArgumentException.class, () ->
            repository.produce("test", "events", Optional.of("{}"), headers, Optional.of("key"),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of("events-value"),
                false, Optional.empty(), HEADER));
        verifyNoInteractions(producer);
    }

    @Test
    void batchGeneratesOneBinaryHeaderPerSideForEachMessage() throws Exception {
        Schema key = register("events-key", 10);
        Schema value = register("events-value", 11);
        when(kafka.getProducer("test")).thenReturn(producer);
        when(producer.send(any())).thenReturn(CompletableFuture.completedFuture(null));

        var results = repository.produce("test", "events", Optional.of("{}={\"n\":1}\n{}={\"n\":2}"),
            List.of(new KeyValue<>("trace", "abc")), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.of("events-key"), Optional.of("events-value"), true, Optional.of("="), HEADER);

        verify(producer, times(2)).send(sent.capture());
        assertEquals(2, results.size());
        assertNotSame(results.get(0).headers(), results.get(1).headers());
        int n = 1;
        for (var record : sent.getAllValues()) {
            assertArrayEquals("{}".getBytes(UTF_8), record.key());
            assertArrayEquals(("{\"n\":" + n++ + "}").getBytes(UTF_8), record.value());
            Header[] headers = record.headers().toArray();
            assertEquals(3, headers.length);
            assertArrayEquals("abc".getBytes(UTF_8), headers[0].value());
            assertEquals(SchemaId.KEY_SCHEMA_ID_HEADER, headers[1].key());
            assertArrayEquals(new SchemaId(JsonSchema.TYPE, 10, key.getGuid()).guidToBytes(), headers[1].value());
            assertEquals(SchemaId.VALUE_SCHEMA_ID_HEADER, headers[2].key());
            assertArrayEquals(new SchemaId(JsonSchema.TYPE, 11, value.getGuid()).guidToBytes(), headers[2].value());
        }
    }

    @Test
    void tombstoneOnlyCarriesTheKeySchema() throws Exception {
        register("events-key", 10);
        when(kafka.getProducer("test")).thenReturn(producer);
        when(producer.send(any())).thenReturn(CompletableFuture.completedFuture(null));

        repository.produce("test", "events", Optional.empty(), List.of(), Optional.of("{}"),
            Optional.empty(), Optional.empty(), Optional.of("events-key"), Optional.of("events-value"),
            false, Optional.empty(), HEADER);

        verify(producer).send(sent.capture());
        var record = sent.getValue();
        assertNull(record.value());
        assertNotNull(record.headers().lastHeader(SchemaId.KEY_SCHEMA_ID_HEADER));
        assertNull(record.headers().lastHeader(SchemaId.VALUE_SCHEMA_ID_HEADER));
    }
}
