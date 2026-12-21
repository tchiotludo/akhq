package org.akhq.modules.schemaregistry;

import io.confluent.kafka.schemaregistry.avro.AvroSchema;
import io.confluent.kafka.serializers.schema.id.DualSchemaIdDeserializer;
import io.confluent.kafka.serializers.schema.id.SchemaId;
import org.akhq.utils.ContentUtils;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;

import java.nio.ByteBuffer;

public final class ConfluentSchemaId {
    private static final DualSchemaIdDeserializer DESERIALIZER = new DualSchemaIdDeserializer();
    private static final int GUID_SIZE = 2 * Long.BYTES;

    private ConfluentSchemaId() {}

    public static boolean hasSchemaHeader(Headers headers, boolean isKey) {
        Header header = headers == null ? null : headers.lastHeader(
            isKey ? SchemaId.KEY_SCHEMA_ID_HEADER : SchemaId.VALUE_SCHEMA_ID_HEADER);
        return header != null && isEncodedId(header.value());
    }

    private static boolean isEncodedId(byte[] bytes) {
        // Protobuf headers can also contain message indexes after the identifier.
        return bytes != null && ((bytes.length >= 1 + GUID_SIZE && bytes[0] == SchemaId.MAGIC_BYTE_V1)
            || (bytes.length >= 1 + SchemaId.ID_SIZE && bytes[0] == SchemaId.MAGIC_BYTE_V0 && bytes[1] >= 0));
    }

    public static String read(String topic, boolean isKey, Headers headers, byte[] payload) {
        // Without a schema header, only the legacy magic byte identifies a framed payload.
        if (headers == null && (payload.length < 1 + SchemaId.ID_SIZE || payload[0] != SchemaId.MAGIC_BYTE_V0)) {
            return null;
        }
        // Read only the common identifier. The Protobuf deserializer will also read the indexes.
        SchemaId id = new SchemaId(AvroSchema.TYPE);
        DESERIALIZER.deserialize(topic, isKey, headers, payload, id);
        return identifier(id);
    }

    public static String display(Header header) {
        if ((SchemaId.KEY_SCHEMA_ID_HEADER.equals(header.key()) || SchemaId.VALUE_SCHEMA_ID_HEADER.equals(header.key()))
            && isEncodedId(header.value())) {
            SchemaId id = new SchemaId(AvroSchema.TYPE);
            id.fromBytes(ByteBuffer.wrap(header.value()));
            return identifier(id);
        }
        return String.valueOf(ContentUtils.convertToObject(header.value()));
    }

    private static String identifier(SchemaId id) {
        if (id.getGuid() != null) {
            return id.getGuid().toString();
        }
        return id.getId() != null && id.getId() >= 0 ? id.getId().toString() : null;
    }
}
