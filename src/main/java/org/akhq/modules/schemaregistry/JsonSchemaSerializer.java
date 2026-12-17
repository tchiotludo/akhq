package org.akhq.modules.schemaregistry;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.confluent.kafka.schemaregistry.ParsedSchema;
import io.confluent.kafka.schemaregistry.json.JsonSchema;
import io.confluent.kafka.schemaregistry.json.jackson.Jackson;
import lombok.extern.slf4j.Slf4j;
import org.akhq.configs.SchemaRegistryType;
import org.everit.json.schema.ValidationException;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

@Slf4j
public class JsonSchemaSerializer extends SchemaSerializer {
    private final JsonSchema jsonSchema;
    private static final ObjectMapper objectMapper = Jackson.newObjectMapper();


    public static JsonSchemaSerializer newInstance(int schemaId, ParsedSchema parsedSchema, SchemaRegistryType schemaRegistryType) {
        if (supports(parsedSchema)) {
            return new JsonSchemaSerializer(schemaId, (JsonSchema) parsedSchema, schemaRegistryType);
        }
        String errorMsg = String.format("Schema %s has not supported schema type expected %s but found %s", parsedSchema.name(), JsonSchema.TYPE, parsedSchema.schemaType());
        throw new IllegalArgumentException(errorMsg);
    }

    @Override
    protected byte[] serializePayload(String json) {
        try {
            jsonSchema.validate(objectMapper.readTree(json));
        } catch (JsonProcessingException e) {
            String errorMsg = String.format("Provided json [%s] is not valid according to schema", json);
            log.error(errorMsg);
            throw new RuntimeException(errorMsg, e);
        } catch (ValidationException e) {
            String validationErrorMsg = String.format(
                "Provided json message is not valid according to jsonSchema (id=%d): %s",
                schemaId,
                e.getMessage()
            );
            throw new IllegalArgumentException(validationErrorMsg);
        }
        return json.getBytes(StandardCharsets.UTF_8);
    }

    public static boolean supports(ParsedSchema parsedSchema) {
        return Objects.equals(JsonSchema.TYPE, parsedSchema.schemaType());
    }

    private JsonSchemaSerializer(int schemaId, JsonSchema jsonSchema, SchemaRegistryType schemaRegistryType) {
        super(schemaId, jsonSchema.schemaType(), schemaRegistryType);
        this.jsonSchema = jsonSchema;
    }
}
