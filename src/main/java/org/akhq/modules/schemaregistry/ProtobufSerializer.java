package org.akhq.modules.schemaregistry;

import java.io.IOException;
import java.util.Objects;

import org.akhq.configs.SchemaRegistryType;

import com.google.protobuf.util.JsonFormat;

import io.confluent.kafka.schemaregistry.ParsedSchema;
import io.confluent.kafka.schemaregistry.protobuf.ProtobufSchema;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

@Singleton
@Slf4j
public class ProtobufSerializer extends SchemaSerializer {
    private final ProtobufSchema protobufSchema;

    public static boolean supports(ParsedSchema parsedSchema) {
        return Objects.equals(ProtobufSchema.TYPE, parsedSchema.schemaType());
    }

    public static ProtobufSerializer newInstance(int schemaId, ParsedSchema parsedSchema, SchemaRegistryType schemaRegistryType) {
        if (supports(parsedSchema)) {
            return new ProtobufSerializer(schemaId, (ProtobufSchema) parsedSchema, schemaRegistryType);
        } else {
            String errorMsg = String
                .format("Schema %s has not supported schema type expected %s but found %s", parsedSchema.name(), ProtobufSchema.TYPE,
                    parsedSchema.schemaType());
            throw new IllegalArgumentException(errorMsg);
        }
    }

    @Override
    protected byte[] serializePayload(String json) {
        try {
            return this.fromJsonToProtobuf(json.trim(), protobufSchema, schemaId);
        } catch (IOException e) {
            log.error("Cannot serialize value", e);
            throw new RuntimeException("Cannot serialize value", e);
        }
    }

    private byte[] fromJsonToProtobuf(String json, ProtobufSchema schema, int schemaId) throws IOException {
        log.trace("encoding message {} with schema {} and id {}", json, schema, schemaId);
        final com.google.protobuf.DynamicMessage.Builder messageBuilder = schema.newMessageBuilder();
        JsonFormat.parser().merge(json, messageBuilder);

        return messageBuilder.build().toByteArray();
    }

    private ProtobufSerializer(int schemaId, ProtobufSchema protobufSchema, SchemaRegistryType schemaRegistryType) {
        super(schemaId, protobufSchema.schemaType(), schemaRegistryType);
        this.protobufSchema = protobufSchema;
    }
}
