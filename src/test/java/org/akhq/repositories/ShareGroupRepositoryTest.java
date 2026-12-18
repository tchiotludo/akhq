package org.akhq.repositories;

import org.akhq.AbstractTest;
import org.akhq.KafkaTestCluster;
import org.akhq.models.ShareGroup;
import org.akhq.modules.AbstractKafkaWrapper;
import org.akhq.utils.Pagination;
import org.apache.kafka.clients.admin.ShareGroupDescription;
import org.apache.kafka.clients.admin.SharePartitionOffsetInfo;
import org.apache.kafka.common.GroupState;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.TopicAuthorizationException;
import org.codehaus.httpcache4j.uri.URIBuilder;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class ShareGroupRepositoryTest extends AbstractTest {
    @Inject
    protected ShareGroupRepository shareGroupRepository;

    @Test
    void list() throws ExecutionException, InterruptedException {
        assertEquals(KafkaTestCluster.SHARE_GROUP_COUNT, shareGroupRepository.list(
            KafkaTestCluster.CLUSTER_ID,
            new Pagination(100, URIBuilder.empty(), 1),
            Optional.empty(),
            List.of()
        ).size());
    }

    @Test
    void listWithConsumerGroupRegex() throws ExecutionException, InterruptedException {
        assertEquals(0, shareGroupRepository.list(
            KafkaTestCluster.CLUSTER_ID,
            new Pagination(100, URIBuilder.empty(), 1),
            Optional.empty(),
            List.of("consumer-.*")
        ).size());
    }

    @Test
    void search() throws ExecutionException, InterruptedException {
        assertEquals(1, shareGroupRepository.list(
            KafkaTestCluster.CLUSTER_ID,
            new Pagination(100, URIBuilder.empty(), 1),
            Optional.of("share"),
            List.of()
        ).size());

        assertEquals(0, shareGroupRepository.list(
            KafkaTestCluster.CLUSTER_ID,
            new Pagination(100, URIBuilder.empty(), 1),
            Optional.of("consu"),
            List.of()
        ).size());
    }

    @Test
    void findByNameWithConsumerGroupRegex() throws ExecutionException, InterruptedException {
        assertThrows(GroupIdNotFoundException.class, () -> {
            shareGroupRepository.findByName(KafkaTestCluster.CLUSTER_ID, KafkaTestCluster.SHARE_GROUP, List.of("consumer-.*"));
        });

        assertEquals(1, shareGroupRepository.findByName(
            KafkaTestCluster.CLUSTER_ID,
            List.of(KafkaTestCluster.SHARE_GROUP, "unknown"),
            List.of("share-.*", "unknown")
        ).size());
    }

    @Test
    void findByNameWithoutTopicOffsets() throws ExecutionException, InterruptedException {
        AbstractKafkaWrapper kafkaWrapper = Mockito.mock(AbstractKafkaWrapper.class);
        TopicPartition partition = new TopicPartition("hidden", 0);
        when(kafkaWrapper.describeShareGroups(anyString(), anyList())).thenReturn(Map.of(
            "workers", new ShareGroupDescription("workers", List.of(), GroupState.EMPTY, new Node(1, "kafka", 9092), 0, 0)
        ));
        when(kafkaWrapper.shareGroupsOffsets(anyString(), anyList())).thenReturn(Map.of(
            "workers", Map.of(partition, new SharePartitionOffsetInfo(5, Optional.empty(), Optional.of(3L)))
        ));
        // As Logger.call reports a topic AKHQ is not allowed to describe
        when(kafkaWrapper.describeTopicsOffsets(anyString(), anyList()))
            .thenThrow(new RuntimeException("Error for Describe Topics Offsets", new TopicAuthorizationException(Set.of("hidden"))));

        ShareGroupRepository repository = new ShareGroupRepository();
        repository.kafkaWrapper = kafkaWrapper;

        ShareGroup group = repository.findByName("cluster", List.of("workers"), List.of()).get(0);

        assertEquals(5L, group.getOffsets().get(0).getStartOffset().get());
        assertTrue(group.getOffsets().get(0).getFirstOffset().isEmpty());
    }
}
