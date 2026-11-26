package org.akhq.repositories;

import org.akhq.configs.SchemaRegistryType;
import org.akhq.models.KeyValue;
import org.akhq.models.Schema;
import org.akhq.modules.KafkaModule;
import org.akhq.modules.schemaregistry.RecordWithSchemaSerializerFactory;
import org.akhq.modules.schemaregistry.SchemaSerializer;
import org.apache.avro.SchemaBuilder;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AzureRecordProduceTest {
    private static final String CLUSTER_ID = "azure";
    private static final String SCHEMA_ID = "123e4567-e89b-12d3-a456-426614174000";

    @Test
    void addsAzureSchemaIdToContentTypeHeader() throws Exception {
        KafkaModule kafkaModule = mock(KafkaModule.class);
        SchemaRegistryRepository schemaRegistryRepository = mock(SchemaRegistryRepository.class);
        RecordWithSchemaSerializerFactory serializerFactory = mock(RecordWithSchemaSerializerFactory.class);
        KafkaProducer<byte[], byte[]> producer = mock(KafkaProducer.class);
        SchemaSerializer serializer = mock(SchemaSerializer.class);
        Schema schema = schema();

        when(schemaRegistryRepository.getSchemaRegistryType(CLUSTER_ID)).thenReturn(SchemaRegistryType.AZURE);
        when(schemaRegistryRepository.getLatestVersion(CLUSTER_ID, "events")).thenReturn(schema);
        when(serializerFactory.createSerializer(CLUSTER_ID, schema)).thenReturn(serializer);
        when(serializer.serialize("{\"id\": 7}")).thenReturn(new byte[]{1, 2, 3});
        when(kafkaModule.getProducer(CLUSTER_ID)).thenReturn(producer);
        when(producer.send(any(ProducerRecord.class)))
            .thenReturn(CompletableFuture.completedFuture(mock(RecordMetadata.class)));

        RecordRepository repository = new RecordRepository();
        setField(repository, "kafkaModule", kafkaModule);
        setField(repository, "schemaRegistryRepository", schemaRegistryRepository);
        setField(repository, "serializerFactory", serializerFactory);

        repository.produce(
            CLUSTER_ID,
            "events-topic",
            Optional.of("{\"id\": 7}"),
            List.of(new KeyValue<>("content-type", "old"), new KeyValue<>("trace-id", "42")),
            Optional.of("key"),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of("events")
        );

        var producerRecord = org.mockito.Mockito.mockingDetails(producer).getInvocations().stream()
            .findFirst()
            .orElseThrow()
            .getArgument(0, ProducerRecord.class);
        assertEquals("avro/binary+" + SCHEMA_ID, new String(producerRecord.headers().lastHeader("content-type").value()));
        assertEquals("42", new String(producerRecord.headers().lastHeader("trace-id").value()));
        assertEquals(1L, StreamSupport.stream(producerRecord.headers().headers("content-type").spliterator(), false).count());
    }

    @Test
    void rejectsAzureKeySchema() throws Exception {
        SchemaRegistryRepository schemaRegistryRepository = mock(SchemaRegistryRepository.class);
        when(schemaRegistryRepository.getSchemaRegistryType(CLUSTER_ID)).thenReturn(SchemaRegistryType.AZURE);

        RecordRepository repository = new RecordRepository();
        setField(repository, "schemaRegistryRepository", schemaRegistryRepository);

        assertThrows(IllegalArgumentException.class, () -> repository.produce(
            CLUSTER_ID,
            "events-topic",
            Optional.of("value"),
            List.of(),
            Optional.of("key"),
            Optional.empty(),
            Optional.empty(),
            Optional.of("key-schema"),
            Optional.empty()
        ));
    }

    @Test
    void rejectsAzureValueWithoutSchema() throws Exception {
        SchemaRegistryRepository schemaRegistryRepository = mock(SchemaRegistryRepository.class);
        when(schemaRegistryRepository.getSchemaRegistryType(CLUSTER_ID)).thenReturn(SchemaRegistryType.AZURE);

        RecordRepository repository = new RecordRepository();
        setField(repository, "schemaRegistryRepository", schemaRegistryRepository);

        assertThrows(IllegalArgumentException.class, () -> repository.produce(
            CLUSTER_ID,
            "events-topic",
            Optional.of("value"),
            List.of(),
            Optional.of("key"),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty()
        ));
    }

    @Test
    void producesAzureValueWithoutKafkaTopicConfigLookupWhenKeyIsAbsent() throws Exception {
        KafkaModule kafkaModule = mock(KafkaModule.class);
        SchemaRegistryRepository schemaRegistryRepository = mock(SchemaRegistryRepository.class);
        ConfigRepository configRepository = mock(ConfigRepository.class);
        RecordWithSchemaSerializerFactory serializerFactory = mock(RecordWithSchemaSerializerFactory.class);
        KafkaProducer<byte[], byte[]> producer = mock(KafkaProducer.class);
        SchemaSerializer serializer = mock(SchemaSerializer.class);
        Schema schema = schema();

        when(schemaRegistryRepository.getSchemaRegistryType(CLUSTER_ID)).thenReturn(SchemaRegistryType.AZURE);
        when(schemaRegistryRepository.getLatestVersion(CLUSTER_ID, "events")).thenReturn(schema);
        when(serializerFactory.createSerializer(CLUSTER_ID, schema)).thenReturn(serializer);
        when(serializer.serialize("{\"id\": 7}")).thenReturn(new byte[]{1, 2, 3});
        when(kafkaModule.getProducer(CLUSTER_ID)).thenReturn(producer);
        when(producer.send(any(ProducerRecord.class)))
            .thenReturn(CompletableFuture.completedFuture(mock(RecordMetadata.class)));

        RecordRepository repository = new RecordRepository();
        setField(repository, "kafkaModule", kafkaModule);
        setField(repository, "schemaRegistryRepository", schemaRegistryRepository);
        setField(repository, "configRepository", configRepository);
        setField(repository, "serializerFactory", serializerFactory);

        repository.produce(
            CLUSTER_ID,
            "events-topic",
            Optional.of("{\"id\": 7}"),
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of("events")
        );

        verify(configRepository, never()).findByTopic(eq(CLUSTER_ID), anyString());
        verify(producer).send(any(ProducerRecord.class));
    }

    private Schema schema() {
        org.apache.avro.Schema avroSchema = SchemaBuilder.record("Event")
            .fields()
            .name("id").type().intType().noDefault()
            .endRecord();
        return new Schema(SCHEMA_ID, "events", 1, avroSchema, avroSchema.toString());
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
