package org.akhq.modules.schemaregistry;

import org.apache.avro.Schema;
import org.apache.avro.SchemaBuilder;
import org.apache.avro.generic.GenericDatumReader;
import org.apache.avro.generic.GenericRecord;
import org.apache.avro.io.BinaryDecoder;
import org.apache.avro.io.DecoderFactory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AzureAvroSerializerTest {
    private static final Schema SCHEMA = SchemaBuilder.record("Event")
        .namespace("org.akhq")
        .fields()
        .name("id").type().intType().noDefault()
        .name("name").type().stringType().noDefault()
        .endRecord();

    @Test
    void serializesRawAvroBinaryWithoutConfluentWireFormat() throws Exception {
        AzureAvroSerializer serializer = new AzureAvroSerializer(SCHEMA);

        byte[] payload = serializer.serialize("{\"id\": 7, \"name\": \"azure\"}");
        BinaryDecoder decoder = DecoderFactory.get().binaryDecoder(payload, null);
        GenericRecord record = new GenericDatumReader<GenericRecord>(SCHEMA).read(null, decoder);

        assertEquals(7, record.get("id"));
        assertEquals("azure", record.get("name").toString());
    }
}
