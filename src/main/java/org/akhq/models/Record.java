package org.akhq.models;

import com.amazonaws.services.schemaregistry.deserializers.GlueSchemaRegistryDeserializerDataParser;
import com.amazonaws.services.schemaregistry.deserializers.GlueSchemaRegistryKafkaDeserializer;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonView;
import com.google.protobuf.Message;
import com.google.protobuf.util.JsonFormat;
import io.confluent.kafka.schemaregistry.ParsedSchema;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;
import io.confluent.kafka.schemaregistry.client.rest.exceptions.RestClientException;
import io.confluent.kafka.schemaregistry.json.JsonSchema;
import io.confluent.kafka.schemaregistry.protobuf.ProtobufSchema;
import lombok.*;
import org.akhq.configs.SchemaRegistryType;
import org.akhq.modules.schemaregistry.ConfluentSchemaId;
import org.akhq.modules.schemaregistry.SchemaDeserializers;
import org.akhq.utils.AvroToJsonDeserializer;
import org.akhq.utils.AvroToJsonSerializer;
import org.akhq.utils.ConsumerOffsetsDecoder;
import org.akhq.utils.ProtobufToJsonDeserializer;
import org.apache.avro.generic.GenericRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.record.TimestampType;
import org.apache.kafka.common.serialization.Deserializer;
import org.apache.kafka.coordinator.transaction.TransactionLog;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.stream.Collectors;

@ToString
@EqualsAndHashCode
@Getter
@NoArgsConstructor
public class Record {

    @Setter
    private Topic topic;
    @JsonView(Views.Download.class)
    private int partition;
    @JsonView(Views.Download.class)
    private long offset;
    @JsonView(Views.Download.class)
    private ZonedDateTime timestamp;
    @JsonIgnore
    private TimestampType timestampType;
    @JsonView(Views.Download.class)
    private String keySchemaId;
    private String keySubject;
    @JsonView(Views.Download.class)
    private String valueSchemaId;
    private String valueSubject;
    @JsonView(Views.Download.class)
    private List<KeyValue<String, String>> headers = new ArrayList<>();
    @JsonIgnore
    private SchemaDeserializers keyDeserializers;
    @JsonIgnore
    private SchemaDeserializers valueDeserializers;
    @JsonIgnore
    private Headers kafkaHeaders;
    @JsonIgnore
    private AvroToJsonSerializer avroToJsonSerializer;

    @JsonIgnore
    private SchemaRegistryClient client;

    @JsonIgnore
    private ProtobufToJsonDeserializer protobufToJsonDeserializer;

    @JsonIgnore
    private AvroToJsonDeserializer avroToJsonDeserializer;

    @Getter(AccessLevel.NONE)
    private byte[] bytesKey;

    @JsonView(Views.Download.class)
    @Getter(AccessLevel.NONE)
    private String key;

    @Getter(AccessLevel.NONE)
    private byte[] bytesValue;

    @JsonView(Views.Download.class)
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private String value;

    @JsonIgnore
    private final List<String> exceptions = new ArrayList<>();

    @Getter(AccessLevel.NONE)
    private SchemaRegistryType schemaRegistryType;

    @Getter(AccessLevel.NONE)
    private Boolean truncated;
    @JsonIgnore
    private Deserializer awsGlueKafkaDeserializer;
    @JsonIgnore
    private final ConsumerOffsetsDecoder consumerOffsetsDecoder = new ConsumerOffsetsDecoder();

    public Record(RecordMetadata record, SchemaRegistryType registryType, byte[] key, byte[] value,
                  Headers headers, Topic topic) {
        this.schemaRegistryType = registryType;
        this.topic = topic;
        this.partition = record.partition();
        this.offset = record.offset();
        this.timestamp = ZonedDateTime.ofInstant(Instant.ofEpochMilli(record.timestamp()), ZoneId.systemDefault());
        this.bytesKey = key;
        this.bytesValue = value;
        readHeaders(headers);
        this.keySchemaId = getSchemaId(key, true);
        this.valueSchemaId = getSchemaId(value, false);
        this.truncated = false;
    }

    public Record(SchemaRegistryClient client, ConsumerRecord<byte[], byte[]> record, SchemaRegistryType schemaRegistryType,
                  SchemaDeserializers keyDeserializers, SchemaDeserializers valueDeserializers, AvroToJsonSerializer avroToJsonSerializer,
                  ProtobufToJsonDeserializer protobufToJsonDeserializer, AvroToJsonDeserializer avroToJsonDeserializer, byte[] bytesValue, Topic topic, Deserializer awsGlueKafkaDeserializer) {
        this.schemaRegistryType = schemaRegistryType;
        readHeaders(record.headers());
        this.client = client;
        this.topic = topic;
        this.partition = record.partition();
        this.offset = record.offset();
        this.timestamp = ZonedDateTime.ofInstant(Instant.ofEpochMilli(record.timestamp()), ZoneId.systemDefault());
        this.timestampType = record.timestampType();
        this.bytesKey = record.key();
        this.awsGlueKafkaDeserializer = awsGlueKafkaDeserializer;
        this.keySchemaId = getSchemaId(this.bytesKey, true);
        this.keySubject = getSchemaSubject(this.keySchemaId, this.bytesKey);
        this.bytesValue = bytesValue;
        this.valueSchemaId = getSchemaId(this.bytesValue, false);
        this.valueSubject = getSchemaSubject(this.valueSchemaId, this.bytesValue);

        this.keyDeserializers = keyDeserializers;
        this.valueDeserializers = valueDeserializers;
        this.protobufToJsonDeserializer = protobufToJsonDeserializer;
        this.avroToJsonDeserializer = avroToJsonDeserializer;
        this.avroToJsonSerializer = avroToJsonSerializer;
        this.truncated = false;
    }

    private void readHeaders(Headers headers) {
        this.kafkaHeaders = schemaRegistryType == SchemaRegistryType.CONFLUENT ? headers : null;
        for (Header header : headers) {
            this.headers.add(new KeyValue<>(header.key(), ConfluentSchemaId.display(header)));
        }
    }

    public String getKey() {
        if (this.key == null) {
            this.key = convertToString(bytesKey, keySchemaId, true);
        }

        return this.key;
    }

    @JsonIgnore
    public String getKeyAsBase64() {
        if (bytesKey == null) {
            return null;
        } else {
            return new String(Base64.getEncoder().encode(bytesKey));
        }
    }

    public String getValue() {
        if (this.value == null) {
            this.value = convertToString(bytesValue, valueSchemaId, false);
        }

        return this.value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public void setTruncated(Boolean truncated) {
        this.truncated = truncated;
    }

    /**
     * Only serialized when the value was truncated, so the UI can flag it and exports stay unchanged.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public Boolean getTruncated() {
        return Boolean.TRUE.equals(truncated) ? Boolean.TRUE : null;
    }

    private String convertToString(byte[] payload, String schemaId, boolean isKey) {
        if (payload == null) {
            return null;
        } else if (schemaId != null && (client != null || awsGlueKafkaDeserializer != null)) {
            try {
                if (this.awsGlueKafkaDeserializer != null) {
                    return this.awsGlueKafkaDeserializer.deserialize(this.topic.getName(), payload).toString();
                }

                SchemaDeserializers readers = isKey ? keyDeserializers : valueDeserializers;
                ParsedSchema schema = lookupSchema(schemaId);
                Deserializer<?> reader = switch (schema.schemaType()) {
                    case ProtobufSchema.TYPE -> readers.protobuf();
                    case JsonSchema.TYPE -> readers.json();
                    default -> readers.avro();
                };
                Object decoded = reader.deserialize(topic.getName(), schemaHeaders(isKey), payload);
                if (decoded instanceof Message message) {
                    return avroToJsonSerializer.getMapper().readTree(JsonFormat.printer().print(message)).toString();
                }
                if (decoded instanceof GenericRecord record) {
                    return avroToJsonSerializer.toJson(record);
                }
                return String.valueOf(decoded);
            } catch (Exception exception) {
                this.exceptions.add(exception.getMessage());

                return new String(payload);
            }
        } else if (topic.isInternalTopic() && topic.getName().equals("__consumer_offsets")) {
            try {
                return decodeConsumerOffsets(payload, isKey);
            } catch (Exception exception) {
                this.exceptions.add(Optional.ofNullable(exception.getMessage())
                        .filter(msg -> !msg.isBlank())
                        .orElseGet(() -> exception.getClass().getCanonicalName()));

                return new String(payload);
            }
        } else if (topic.isInternalTopic() && topic.getName().equals("__transaction_state")) {
            try {
                return decodeTransactionState(payload, isKey);
            } catch (Exception exception) {
                this.exceptions.add(Optional.ofNullable(exception.getMessage())
                    .filter(msg -> !msg.isBlank())
                    .orElseGet(() -> exception.getClass().getCanonicalName()));

                return new String(payload);
            }
        } else {
            if (protobufToJsonDeserializer != null) {
                try {
                    String record = protobufToJsonDeserializer.deserialize(topic.getName(), payload, isKey);
                    if (record != null) {
                        return record;
                    }
                } catch (Exception exception) {
                    this.exceptions.add(exception.getMessage());

                    return new String(payload);
                }
            }

            if (avroToJsonDeserializer != null) {
                try {
                    String record = avroToJsonDeserializer.deserialize(topic.getName(), payload, isKey);
                    if (record != null) {
                        return record;
                    }
                } catch (Exception exception) {
                    this.exceptions.add(exception.getMessage());

                    return new String(payload);
                }
            }
            return new String(payload);
        }
    }

    @JsonIgnore
    public Collection<String> getHeadersKeySet() {
        return headers
            .stream()
            .map(KeyValue::getKey)
            .collect(Collectors.toList());
    }

    @JsonIgnore
    public Collection<String> getHeadersValues() {
        return headers
            .stream()
            .map(KeyValue::getValue)
            .collect(Collectors.toList());
    }

    private String decodeConsumerOffsets(byte[] payload, boolean isKey) throws Exception {
        try {
            if (isKey) {
                return consumerOffsetsDecoder.decode(payload, null).key().toString();
            }
            return Optional.ofNullable(consumerOffsetsDecoder.decode(this.bytesKey, payload).value())
                .map(value -> value.message().toString())
                .orElse("null");
        } catch (Exception | LinkageError throwable) {
            return decodeConsumerOffsetsLegacy(payload, isKey);
        }
    }

    private String decodeConsumerOffsetsLegacy(byte[] payload, boolean isKey) throws Exception {
        Class<?> groupMetadataManagerClass = Class.forName("kafka.coordinator.group.GroupMetadataManager");
        if (isKey) {
            Object key = groupMetadataManagerClass
                .getMethod("readMessageKey", ByteBuffer.class)
                .invoke(null, ByteBuffer.wrap(payload));
            return key.getClass().getMethod("key").invoke(key).toString();
        }
        Object value = groupMetadataManagerClass
            .getMethod("readOffsetMessageValue", ByteBuffer.class)
            .invoke(null, ByteBuffer.wrap(payload));
        return value.toString();
    }

    private String decodeTransactionState(byte[] payload, boolean isKey) throws Exception {
        if (isKey) {
            TransactionLog.ReadResult result = TransactionLog.read(ByteBuffer.wrap(payload), null);
            return result instanceof TransactionLog.TxnTombstone tombstone ? tombstone.transactionId() : result.toString();
        }
        if (this.bytesKey == null) {
            return new String(payload);
        }
        return TransactionLog.read(ByteBuffer.wrap(this.bytesKey), ByteBuffer.wrap(payload)).toString();
    }

    private Headers schemaHeaders(boolean isKey) {
        return ConfluentSchemaId.hasSchemaHeader(kafkaHeaders, isKey) ? kafkaHeaders : null;
    }

    private String getSchemaId(byte[] payload, boolean isKey) {
        if (payload == null || topic.isInternalTopic()) {
            return null;
        }
        try {
            if (awsGlueKafkaDeserializer != null) {
                ByteBuffer byteBuffer = ByteBuffer.wrap(payload);
                GlueSchemaRegistryDeserializerDataParser dataParser = GlueSchemaRegistryDeserializerDataParser.getInstance();

                UUID schemaVersionId = dataParser.getSchemaVersionId(byteBuffer);
                return schemaVersionId.toString();
            }

            if (schemaRegistryType == SchemaRegistryType.CONFLUENT) {
                return ConfluentSchemaId.read(topic.getName(), isKey, schemaHeaders(isKey), payload);
            }

            ByteBuffer buffer = ByteBuffer.wrap(payload);
            byte magicBytes = buffer.get();
            int schemaId = buffer.getInt();

            if (magicBytes == schemaRegistryType.getMagicByte() && schemaId >= 0) {
                return String.valueOf(schemaId);
            }
        } catch (Exception ignore) {

        }
        return null;
    }

    private ParsedSchema lookupSchema(String schemaId) throws IOException, RestClientException {
        return schemaId.contains("-")
            ? client.getSchemaByGuid(schemaId, null)
            : client.getSchemaById(Integer.parseInt(schemaId));
    }

    private String getSchemaSubject(String schemaId, byte[] payload) {
        if (schemaId == null || client == null) {
            return null;
        }
        try {
            if(awsGlueKafkaDeserializer!= null) {
                return  ( (GlueSchemaRegistryKafkaDeserializer) awsGlueKafkaDeserializer)
                    .getGlueSchemaRegistryDeserializationFacade().getSchema(payload).getSchemaName();
            }

            ParsedSchema schemaById = lookupSchema(schemaId);
            if (schemaById == null) {
                return null;
            }
            return schemaById.name();
        } catch (Exception ignore) {

        }
        return null;
    }

    /**
     * Jackson views declaration
     */
    public static class Views {
        public static class Download {}
    }
}
