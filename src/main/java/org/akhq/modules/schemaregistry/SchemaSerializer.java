package org.akhq.modules.schemaregistry;

import io.confluent.kafka.schemaregistry.protobuf.ProtobufSchema;
import io.confluent.kafka.serializers.schema.id.HeaderSchemaIdSerializer;
import io.confluent.kafka.serializers.schema.id.SchemaId;
import org.akhq.configs.SchemaRegistryType;
import org.apache.kafka.common.header.Headers;

import java.nio.ByteBuffer;
import java.util.List;

public abstract class SchemaSerializer {
    protected final int schemaId;
    private final String schemaType;
    private final SchemaRegistryType registryType;

    protected SchemaSerializer(int schemaId, String schemaType, SchemaRegistryType registryType) {
        this.schemaId = schemaId;
        this.schemaType = schemaType;
        this.registryType = registryType;
    }

    protected abstract byte[] serializePayload(String value);

    private SchemaId identifier(String guid) {
        SchemaId id = new SchemaId(schemaType, schemaId, guid);
        if (ProtobufSchema.TYPE.equals(schemaType)) {
            // AKHQ builds the first message in the schema. Its index travels with the ID.
            id.setMessageIndexes(List.of(0));
        }
        return id;
    }

    public byte[] serialize(String value) {
        byte[] payload = serializePayload(value);
        byte[] prefix = identifier(null).idToBytes();
        prefix[0] = registryType.getMagicByte();
        return ByteBuffer.allocate(prefix.length + payload.length).put(prefix).put(payload).array();
    }

    public byte[] serializeWithHeader(String topic, boolean isKey, Headers headers, String guid, String value) {
        if (registryType != SchemaRegistryType.CONFLUENT || guid == null) {
            throw new IllegalArgumentException("Schema headers require a Confluent schema GUID");
        }
        return new HeaderSchemaIdSerializer().serialize(topic, isKey, headers, serializePayload(value), identifier(guid));
    }
}
