package org.akhq.repositories;

import com.azure.data.schemaregistry.SchemaRegistryClient;
import com.azure.data.schemaregistry.models.SchemaFormat;
import com.azure.data.schemaregistry.models.SchemaProperties;
import com.azure.data.schemaregistry.models.SchemaRegistrySchema;
import org.akhq.configs.Connection;
import org.akhq.configs.SchemaRegistryType;
import org.akhq.modules.AuditModule;
import org.akhq.modules.KafkaModule;
import org.akhq.modules.schemaregistry.AzureSchemaRegistryRestClient;
import org.akhq.models.Schema;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AzureSchemaRegistryRepositoryTest {
    private static final String CLUSTER_ID = "azure";
    private static final String GROUP_NAME = "akhq-group";
    private static final String SUBJECT = "orders";
    private static final String SCHEMA_ID = "123e4567-e89b-12d3-a456-426614174000";
    private static final String DEFINITION = "{\"type\":\"record\",\"name\":\"Order\",\"fields\":[{\"name\":\"id\",\"type\":\"long\"}]}";

    @Test
    void registersAvroSchemaWithAzureSdk() throws Exception {
        KafkaModule kafkaModule = mock(KafkaModule.class);
        AuditModule auditModule = mock(AuditModule.class);
        SchemaRegistryClient azureClient = mock(SchemaRegistryClient.class);
        Connection connection = mock(Connection.class);
        Connection.SchemaRegistry schemaRegistry = mock(Connection.SchemaRegistry.class);
        SchemaProperties properties = mock(SchemaProperties.class);

        when(kafkaModule.getConnection(CLUSTER_ID)).thenReturn(connection);
        when(connection.getSchemaRegistry()).thenReturn(schemaRegistry);
        when(schemaRegistry.getType()).thenReturn(SchemaRegistryType.AZURE);
        when(kafkaModule.getAzureSchemaRegistryClient(CLUSTER_ID)).thenReturn(azureClient);
        when(kafkaModule.getAzureGroupeName(CLUSTER_ID)).thenReturn(GROUP_NAME);
        when(properties.getId()).thenReturn(SCHEMA_ID);
        when(properties.getVersion()).thenReturn(1);
        when(azureClient.registerSchema(GROUP_NAME, SUBJECT, DEFINITION, SchemaFormat.AVRO))
            .thenReturn(properties);
        when(azureClient.getSchema(GROUP_NAME, SUBJECT, 1))
            .thenReturn(new SchemaRegistrySchema(properties, DEFINITION));

        SchemaRegistryRepository repository = new SchemaRegistryRepository();
        setField(repository, "kafkaModule", kafkaModule);
        setField(repository, "auditModule", auditModule);

        Schema registered = repository.register(CLUSTER_ID, SUBJECT, "AVRO", DEFINITION, List.of());

        assertEquals(SCHEMA_ID, registered.getAzureSchemaId());
        assertEquals(SUBJECT, registered.getSubject());
        assertEquals(1, registered.getVersion());
        assertEquals(DEFINITION, registered.getSchema());
        verify(azureClient).registerSchema(GROUP_NAME, SUBJECT, DEFINITION, SchemaFormat.AVRO);
    }

    @Test
    void listsAzureSubjectsAndNonContiguousVersionsThroughRestApi() throws Exception {
        KafkaModule kafkaModule = mock(KafkaModule.class);
        AuditModule auditModule = mock(AuditModule.class);
        AzureSchemaRegistryRestClient restClient = mock(AzureSchemaRegistryRestClient.class);
        SchemaRegistryClient azureClient = mock(SchemaRegistryClient.class);
        Connection connection = mock(Connection.class);
        Connection.SchemaRegistry schemaRegistry = mock(Connection.SchemaRegistry.class);
        SchemaProperties properties = mock(SchemaProperties.class);

        when(kafkaModule.getConnection(CLUSTER_ID)).thenReturn(connection);
        when(connection.getSchemaRegistry()).thenReturn(schemaRegistry);
        when(schemaRegistry.getType()).thenReturn(SchemaRegistryType.AZURE);
        when(kafkaModule.getAzureSchemaRegistryClient(CLUSTER_ID)).thenReturn(azureClient);
        when(kafkaModule.getAzureGroupeName(CLUSTER_ID)).thenReturn(GROUP_NAME);
        when(restClient.listSchemas(CLUSTER_ID, GROUP_NAME)).thenReturn(List.of(SUBJECT, SUBJECT));
        when(restClient.listSchemaVersions(CLUSTER_ID, GROUP_NAME, SUBJECT)).thenReturn(List.of(1, 3, 2));
        when(restClient.getSchemaVersion(CLUSTER_ID, GROUP_NAME, SUBJECT, 3))
            .thenReturn(new AzureSchemaRegistryRestClient.SchemaVersion(
                SCHEMA_ID,
                3,
                DEFINITION,
                "application/json;serialization=Avro"
            ));

        SchemaRegistryRepository repository = new SchemaRegistryRepository();
        setField(repository, "kafkaModule", kafkaModule);
        setField(repository, "auditModule", auditModule);
        setField(repository, "azureSchemaRegistryRestClient", restClient);

        assertEquals(List.of(SUBJECT), repository.all(CLUSTER_ID, Optional.empty(), List.of()));
        Schema latest = repository.getLatestVersion(CLUSTER_ID, SUBJECT);
        assertEquals(SCHEMA_ID, latest.getAzureSchemaId());
        assertEquals(3, latest.getVersion());
        assertEquals(DEFINITION, latest.getSchema());
        verify(restClient).listSchemas(CLUSTER_ID, GROUP_NAME);
        verify(restClient).listSchemaVersions(CLUSTER_ID, GROUP_NAME, SUBJECT);
        verify(restClient).getSchemaVersion(CLUSTER_ID, GROUP_NAME, SUBJECT, 3);
        verifyNoMoreInteractions(restClient);
    }

    @Test
    void resolvesAzureSchemaIdWithItsAvroDefinition() throws Exception {
        KafkaModule kafkaModule = mock(KafkaModule.class);
        AuditModule auditModule = mock(AuditModule.class);
        SchemaRegistryClient azureClient = mock(SchemaRegistryClient.class);
        Connection connection = mock(Connection.class);
        Connection.SchemaRegistry schemaRegistry = mock(Connection.SchemaRegistry.class);
        SchemaProperties properties = mock(SchemaProperties.class);

        when(kafkaModule.getConnection(CLUSTER_ID)).thenReturn(connection);
        when(connection.getSchemaRegistry()).thenReturn(schemaRegistry);
        when(schemaRegistry.getType()).thenReturn(SchemaRegistryType.AZURE);
        when(kafkaModule.getAzureSchemaRegistryClient(CLUSTER_ID)).thenReturn(azureClient);
        when(properties.getName()).thenReturn(SUBJECT);
        when(properties.getVersion()).thenReturn(2);
        when(properties.getFormat()).thenReturn(SchemaFormat.AVRO);
        when(azureClient.getSchema(SCHEMA_ID)).thenReturn(new SchemaRegistrySchema(properties, DEFINITION));

        SchemaRegistryRepository repository = new SchemaRegistryRepository();
        setField(repository, "kafkaModule", kafkaModule);
        setField(repository, "auditModule", auditModule);

        Schema schema = repository.getSubjectsBySchemaId(CLUSTER_ID, SCHEMA_ID).get(0);

        assertEquals(SCHEMA_ID, schema.getAzureSchemaId());
        assertEquals(SUBJECT, schema.getSubject());
        assertEquals(2, schema.getVersion());
        assertEquals(DEFINITION, schema.getSchema());
        verify(azureClient).getSchema(SCHEMA_ID);
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        var field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}