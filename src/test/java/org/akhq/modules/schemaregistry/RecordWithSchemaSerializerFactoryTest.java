package org.akhq.modules.schemaregistry;

import org.akhq.configs.Connection;
import org.akhq.configs.SchemaRegistryType;
import org.akhq.models.Schema;
import org.akhq.modules.KafkaModule;
import org.apache.avro.SchemaBuilder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RecordWithSchemaSerializerFactoryTest {
    @Test
    void createsAzureSerializerWithoutConfluentSchemaLookup() {
        KafkaModule kafkaModule = mock(KafkaModule.class);
        Connection connection = mock(Connection.class);
        Connection.SchemaRegistry schemaRegistry = mock(Connection.SchemaRegistry.class);
        when(kafkaModule.getConnection("azure")).thenReturn(connection);
        when(connection.getSchemaRegistry()).thenReturn(schemaRegistry);
        when(schemaRegistry.getType()).thenReturn(SchemaRegistryType.AZURE);

        org.apache.avro.Schema avroSchema = SchemaBuilder.record("Event")
            .fields()
            .name("id").type().intType().noDefault()
            .endRecord();
        Schema schema = new Schema("schema-id", "events", 1, avroSchema, avroSchema.toString());

        SchemaSerializer serializer = new RecordWithSchemaSerializerFactory(kafkaModule)
            .createSerializer("azure", schema);

        assertInstanceOf(AzureAvroSerializer.class, serializer);
    }
}
