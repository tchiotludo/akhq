package org.akhq.search;

import io.micronaut.context.env.Environment;
import org.akhq.models.Partition;
import org.akhq.models.Topic;
import org.akhq.modules.AzureEventHubOffsetClient;
import org.akhq.repositories.RecordRepository;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TopicSearchPlannerAzureTest {
    private static final String CLUSTER_ID = "azure";
    private static final String TOPIC_NAME = "orders";
    private static final TopicPartition TOPIC_PARTITION = new TopicPartition(TOPIC_NAME, 0);

    private final TopicSearchPlanner planner = new TopicSearchPlanner();
    private final Topic topic = mock(Topic.class);
    private final Partition partition = mock(Partition.class);
    private final KafkaConsumer<byte[], byte[]> consumer = mock(KafkaConsumer.class);
    private final AzureEventHubOffsetClient azureOffsetClient = mock(AzureEventHubOffsetClient.class);
    private final Environment environment = mock(Environment.class);

    @Test
    void oldestPlanUsesAzureBoundsWithoutKafkaOffsetLookups() {
        setUpTopicBounds();
        RecordRepository.Options options = new RecordRepository.Options(environment, CLUSTER_ID, TOPIC_NAME);

        var plan = planner.planOldest(topic, options, consumer, azureOffsetClient);

        assertEquals(new TopicSearchPlanner.PartitionRange(TOPIC_PARTITION, 5, 20), plan.ranges().get(TOPIC_PARTITION));
        verify(consumer, never()).endOffsets(org.mockito.ArgumentMatchers.anyCollection());
        verify(consumer, never()).offsetsForTimes(org.mockito.ArgumentMatchers.anyMap());
    }

    @Test
    void newestPlanUsesAzureBoundsWithoutKafkaOffsetLookups() {
        setUpTopicBounds();
        RecordRepository.Options options = new RecordRepository.Options(environment, CLUSTER_ID, TOPIC_NAME);

        var plan = planner.planNewest(topic, options, consumer, azureOffsetClient);

        assertEquals(new TopicSearchPlanner.PartitionRange(TOPIC_PARTITION, 5, 20), plan.ranges().get(TOPIC_PARTITION));
        verify(consumer, never()).endOffsets(org.mockito.ArgumentMatchers.anyCollection());
        verify(consumer, never()).offsetsForTimes(org.mockito.ArgumentMatchers.anyMap());
    }

    @Test
    void azureTimestampSearchResolvesStartOffsetWithoutKafkaTimestampLookup() {
        setUpTopicBounds();
        RecordRepository.Options options = new RecordRepository.Options(environment, CLUSTER_ID, TOPIC_NAME);
        options.setTimestamp(1_000L);
        when(azureOffsetClient.getOffsetsAtOrAfterTimestamp(CLUSTER_ID, List.of(TOPIC_PARTITION), 1_000L))
            .thenReturn(Map.of(TOPIC_PARTITION, 8L));

        var plan = planner.planOldest(topic, options, consumer, azureOffsetClient);

        assertEquals(new TopicSearchPlanner.PartitionRange(TOPIC_PARTITION, 8, 20), plan.ranges().get(TOPIC_PARTITION));
        verify(consumer, never()).offsetsForTimes(org.mockito.ArgumentMatchers.anyMap());
        verify(consumer, never()).endOffsets(org.mockito.ArgumentMatchers.anyCollection());
    }

    private void setUpTopicBounds() {
        when(environment.getProperty("akhq.topic-data.size", Integer.class, 50)).thenReturn(50);
        when(topic.getPartitions()).thenReturn(List.of(partition));
        when(partition.getTopic()).thenReturn(TOPIC_NAME);
        when(partition.getId()).thenReturn(0);
        when(partition.getFirstOffset()).thenReturn(5L);
        when(partition.getLastOffset()).thenReturn(20L);
    }
}
