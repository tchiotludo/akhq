package org.akhq.repositories;

import org.akhq.AbstractTest;
import org.akhq.KafkaTestCluster;
import org.akhq.utils.Pagination;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.codehaus.httpcache4j.uri.URIBuilder;
import org.junit.jupiter.api.Test;

import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
    void findByNameWithConsumerGroupRegex() throws ExecutionException {
        assertThrows(GroupIdNotFoundException.class, () -> {
            shareGroupRepository.findByName(KafkaTestCluster.CLUSTER_ID, KafkaTestCluster.SHARE_GROUP, List.of("consumer-.*"));
        });

        assertEquals(1, shareGroupRepository.findByName(
            KafkaTestCluster.CLUSTER_ID,
            List.of(KafkaTestCluster.SHARE_GROUP, "unknown"),
            List.of("share-.*", "unknown")
        ).size());
    }
}
