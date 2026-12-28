package org.akhq.controllers;

import org.akhq.models.Schema;
import org.akhq.repositories.SchemaRegistryRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Regression tests for #3528: schema routes must apply the caller's group
 * patterns, not only the cluster check.
 */
class SchemaControllerPatternTest {
    private static final List<String> FILTERS = List.of("team-a-.*");

    private final List<String> checkedResources = new ArrayList<>();

    private SchemaController controller(SchemaRegistryRepository repository) {
        return new SchemaController(repository) {
            @Override
            protected List<String> buildUserBasedResourceFilters(String cluster) {
                return FILTERS;
            }

            @Override
            protected void checkIfClusterAllowed(String cluster) {
            }

            @Override
            protected void checkIfClusterAndResourceAllowed(String cluster, String resource) {
                checkedResources.add(resource);
            }
        };
    }

    @Test
    void listAllAppliesUserPatterns() throws Exception {
        SchemaRegistryRepository repository = mock(SchemaRegistryRepository.class);
        when(repository.all(eq("cluster"), eq(Optional.empty()), eq(FILTERS)))
            .thenReturn(List.of("team-a-value"));

        assertEquals(List.of("team-a-value"), controller(repository).listAll("cluster"));
        verify(repository).all("cluster", Optional.empty(), FILTERS);
    }

    @Test
    void listSchemaForTopicAppliesUserPatterns() throws Exception {
        SchemaRegistryRepository repository = mock(SchemaRegistryRepository.class);
        when(repository.listAll(eq("cluster"), eq(Optional.empty()), eq(FILTERS)))
            .thenReturn(List.of(new Schema(1, "team-a-value", 1)));

        controller(repository).listSchemaForTopic(null, "cluster", "team-a");

        ArgumentCaptor<List<String>> filters = ArgumentCaptor.forClass(List.class);
        verify(repository).listAll(eq("cluster"), eq(Optional.empty()), filters.capture());
        assertEquals(FILTERS, filters.getValue());
    }

    @Test
    void getSubjectBySchemaIdHidesOutOfPatternSubjects() throws Exception {
        SchemaRegistryRepository repository = mock(SchemaRegistryRepository.class);
        when(repository.getSubjectsBySchemaId("cluster", 1)).thenReturn(List.of(
            new Schema(1, "team-b-value", 1),
            new Schema(1, "team-a-value", 1)
        ));

        Schema result = controller(repository).getSubjectBySchemaIdAndTopic(null, "cluster", 1, null);

        assertNotNull(result);
        assertEquals("team-a-value", result.getSubject());
    }

    @Test
    void getSubjectBySchemaIdReturnsNullWhenOnlyOutOfPatternSubjects() throws Exception {
        SchemaRegistryRepository repository = mock(SchemaRegistryRepository.class);
        when(repository.getSubjectsBySchemaId("cluster", 1)).thenReturn(List.of(
            new Schema(1, "team-b-value", 1)
        ));

        assertNull(controller(repository).getSubjectBySchemaIdAndTopic(null, "cluster", 1, "team-b"));
    }

    @Test
    void createChecksSubjectPattern() throws Throwable {
        SchemaRegistryRepository repository = mock(SchemaRegistryRepository.class);
        Schema schema = new Schema(0, "team-b-value", 0);
        when(repository.exist("cluster", "team-b-value")).thenReturn(true);

        assertThrows(IllegalArgumentException.class,
            () -> controller(repository).create("cluster", schema));
        assertEquals(List.of("team-b-value"), checkedResources);
    }
}
