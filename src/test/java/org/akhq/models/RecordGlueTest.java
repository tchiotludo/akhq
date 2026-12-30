package org.akhq.models;

import com.amazonaws.services.schemaregistry.common.AWSSchemaRegistryClient;
import com.amazonaws.services.schemaregistry.deserializers.GlueSchemaRegistryDeserializationFacade;
import com.amazonaws.services.schemaregistry.deserializers.GlueSchemaRegistryKafkaDeserializer;
import com.amazonaws.services.schemaregistry.utils.AWSSchemaRegistryConstants;
import com.amazonaws.services.schemaregistry.utils.AvroRecordType;
import org.akhq.configs.SchemaRegistryType;
import org.akhq.utils.AvroToJsonSerializer;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AnonymousCredentialsProvider;
import software.amazon.awssdk.services.glue.model.DataFormat;
import software.amazon.awssdk.services.glue.model.GetSchemaVersionResponse;

import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RecordGlueTest {
    // Header version, no compression and schema version id
    private static final String GLUE_HEADER = "0300" + "4482601FBE564593B99794D8A2C09B6E";

    @Test
    void shouldConvertAvroLogicalTypes() {
        String schema = """
            {
              "name": "LogicalTypeTest",
              "type": "record",
              "fields": [
                {"name": "DateOnly", "type": {"type": "int", "logicalType": "date"}},
                {"name": "DateTime", "type": {"type": "long", "logicalType": "timestamp-millis"}},
                {"name": "Decimal", "type": {"type": "bytes", "logicalType": "decimal", "precision": 9, "scale": 3}},
                {"name": "TimeOnly", "type": {"type": "int", "logicalType": "time-millis"}}
              ]
            }
            """;

        assertEquals(
            "{\"DateOnly\":\"2024-08-13\",\"DateTime\":\"2024-08-13T09:42:00Z\",\"Decimal\":123.456,\"TimeOnly\":\"11:42:00\"}",
            glueRecord(schema, "D8B702" + "8099EDB1A964" + "0601E240" + "80CD9528").getValue()
        );
    }

    @Test
    void shouldKeepRawValuesWhenALogicalTypeIsNotSupported() {
        String schema = """
            {
              "name": "DurationTest",
              "type": "record",
              "fields": [
                {"name": "id", "type": "string"},
                {"name": "duration", "type": {"type": "fixed", "name": "duration", "size": 12, "logicalType": "duration"}}
              ]
            }
            """;

        assertEquals(
            "{\"id\": \"a\", \"duration\": [1, 0, 0, 0, 2, 0, 0, 0, 3, 0, 0, 0]}",
            glueRecord(schema, "0261" + "010000000200000003000000").getValue()
        );
    }

    private static Record glueRecord(String schema, String avroHex) {
        AWSSchemaRegistryClient client = mock(AWSSchemaRegistryClient.class);
        when(client.getSchemaVersionResponse(anyString())).thenReturn(GetSchemaVersionResponse.builder()
            .dataFormat(DataFormat.AVRO)
            .schemaDefinition(schema)
            .schemaArn("arn:aws:glue:eu-west-1:000000000000:schema/registry/test")
            .build());

        AnonymousCredentialsProvider credentials = AnonymousCredentialsProvider.create();
        Map<String, Object> configs = Map.of(
            AWSSchemaRegistryConstants.AWS_REGION, "eu-west-1",
            AWSSchemaRegistryConstants.AVRO_RECORD_TYPE, AvroRecordType.GENERIC_RECORD.getName()
        );
        GlueSchemaRegistryKafkaDeserializer deserializer = new GlueSchemaRegistryKafkaDeserializer(credentials, configs);
        deserializer.setGlueSchemaRegistryDeserializationFacade(GlueSchemaRegistryDeserializationFacade.builder()
            .configs(configs)
            .credentialProvider(credentials)
            .schemaRegistryClient(client)
            .build());

        byte[] value = HexFormat.of().parseHex(GLUE_HEADER + avroHex);
        Topic topic = new Topic(new TopicDescription("topic", false, List.of()), List.of(), List.of(), false, false);

        return new Record(null, new ConsumerRecord<>("topic", 0, 0, null, value), SchemaRegistryType.GLUE, null, null,
            null, new AvroToJsonSerializer(null), null, null, value, topic, deserializer);
    }
}
