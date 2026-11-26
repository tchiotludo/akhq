package org.akhq.modules;

import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndTimestamp;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.akhq.models.Partition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AbstractKafkaWrapperOffsetsTest {
    private static final String CLUSTER_ID = "azure";
    private static final TopicPartition TOPIC_PARTITION = new TopicPartition("empty-topic", 0);

    private final KafkaModule kafkaModule = mock(KafkaModule.class);
    private final AzureEventHubOffsetClient azureEventHubOffsetClient = mock(AzureEventHubOffsetClient.class);
    private final KafkaConsumer<byte[], byte[]> consumer = mock(KafkaConsumer.class);
    private final TestKafkaWrapper wrapper = new TestKafkaWrapper();

    @BeforeEach
    void setUp() throws Exception {
        Field field = AbstractKafkaWrapper.class.getDeclaredField("kafkaModule");
        field.setAccessible(true);
        field.set(wrapper, kafkaModule);
        field = AbstractKafkaWrapper.class.getDeclaredField("azureEventHubOffsetClient");
        field.setAccessible(true);
        field.set(wrapper, azureEventHubOffsetClient);
        when(kafkaModule.getConsumer(CLUSTER_ID)).thenReturn(consumer);
    }

    @Test
    void emptyNonAzurePartitionsUseEndOffsetWhenTimestampLookupReturnsNull() throws Exception {
        when(consumer.offsetsForTimes(anyMap())).thenReturn(Collections.singletonMap(TOPIC_PARTITION, null));
        when(consumer.endOffsets(anyCollection())).thenReturn(Map.of(TOPIC_PARTITION, 0L));

        var offsets = wrapper.describeTopicsOffsets(CLUSTER_ID, List.of("empty-topic")).get("empty-topic").get(0);

        assertEquals(0L, offsets.getFirstOffset());
        assertEquals(0L, offsets.getLastOffset());
        var order = inOrder(consumer);
        order.verify(consumer).offsetsForTimes(Map.of(TOPIC_PARTITION, 0L));
        order.verify(consumer).endOffsets(List.of(TOPIC_PARTITION));
        order.verify(consumer).close();
    }

    @Test
    void nonEmptyPartitionsStillUseTimestampLookup() throws Exception {
        when(consumer.endOffsets(anyCollection())).thenReturn(Map.of(TOPIC_PARTITION, 10L));
        when(consumer.offsetsForTimes(anyMap()))
            .thenReturn(Map.of(TOPIC_PARTITION, new OffsetAndTimestamp(4L, 0L)));

        var offsets = wrapper.describeTopicsOffsets(CLUSTER_ID, List.of("empty-topic")).get("empty-topic").get(0);

        assertEquals(4L, offsets.getFirstOffset());
        assertEquals(10L, offsets.getLastOffset());
        verify(consumer).offsetsForTimes(Map.of(TOPIC_PARTITION, 0L));
        verify(consumer).close();
    }

    @Test
    void azurePartitionsUseAzureOffsetClientInsteadOfKafkaConsumer() throws Exception {
        when(kafkaModule.isAzureEventHub(CLUSTER_ID)).thenReturn(true);
        when(azureEventHubOffsetClient.getOffsets(CLUSTER_ID, List.of(TOPIC_PARTITION)))
            .thenReturn(Map.of("empty-topic", List.of(new Partition.Offsets(0, 0, 0))));

        var offsets = wrapper.describeTopicsOffsets(CLUSTER_ID, List.of("empty-topic")).get("empty-topic").get(0);

        assertEquals(0L, offsets.getFirstOffset());
        assertEquals(0L, offsets.getLastOffset());
        verify(azureEventHubOffsetClient).getOffsets(CLUSTER_ID, List.of(TOPIC_PARTITION));
        verify(kafkaModule, never()).getConsumer(CLUSTER_ID);
    }

    private static class TestKafkaWrapper extends AbstractKafkaWrapper {
        private final TopicDescription description = new TopicDescription(
            "empty-topic",
            false,
            List.of(new TopicPartitionInfo(0, null, List.of(), List.of()))
        );

        @Override
        public Map<String, TopicDescription> describeTopics(String clusterId, List<String> topics) {
            return Map.of("empty-topic", description);
        }
    }
}
