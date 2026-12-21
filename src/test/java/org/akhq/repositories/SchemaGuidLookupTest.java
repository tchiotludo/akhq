package org.akhq.repositories;

import io.confluent.kafka.schemaregistry.client.rest.RestService;
import io.confluent.kafka.schemaregistry.client.rest.entities.ContextId;
import io.confluent.kafka.schemaregistry.client.rest.entities.SubjectVersion;
import org.akhq.models.Schema;
import org.akhq.modules.KafkaModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SchemaGuidLookupTest {
    @Mock private KafkaModule kafka;
    @Mock private RestService registry;
    @InjectMocks private SchemaRegistryRepository repository;

    @Test
    void resolvesGuidToSubjectsWithinEachRegistryContext() throws Exception {
        UUID guid = UUID.randomUUID();
        when(kafka.getRegistryRestClient("test")).thenReturn(registry);
        when(registry.getAllContextIds(guid.toString()))
            .thenReturn(List.of(new ContextId(".", 7), new ContextId(".orders", 5)));
        when(registry.getAllVersionsById(7)).thenReturn(List.of(new SubjectVersion("events-value", 1)));
        when(registry.getAllVersionsById(5, ":.orders:"))
            .thenReturn(List.of(new SubjectVersion(":.orders:orders-value", 2)));

        List<Schema> matches = repository.getSubjectsBySchemaGuid("test", guid);
        assertEquals(List.of("events-value", ":.orders:orders-value"), matches.stream().map(Schema::getSubject).toList());
        assertEquals(List.of(7, 5), matches.stream().map(Schema::getId).toList());
    }
}
