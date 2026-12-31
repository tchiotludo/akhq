package org.akhq.repositories;

import org.akhq.models.Partition;
import org.akhq.models.Topic;
import org.akhq.modules.KafkaModule;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AzureLastRecordTest {
    private static final String CLUSTER_ID = "azure";
    private static final String TOPIC_NAME = "empty-topic";

    @Test
    void emptyAzureTopicDoesNotRequestOffsetsThroughKafkaConsumer() throws Exception {
        KafkaModule kafkaModule = mock(KafkaModule.class);
        KafkaConsumer<byte[], byte[]> consumer = mock(KafkaConsumer.class);
        TopicRepository topicRepository = mock(TopicRepository.class);
        Topic topic = mock(Topic.class);
        Partition partition = mock(Partition.class);
        when(kafkaModule.isAzureEventHub(CLUSTER_ID)).thenReturn(true);
        when(kafkaModule.getConsumer(CLUSTER_ID)).thenReturn(consumer);
        when(topicRepository.findByName(CLUSTER_ID, List.of(TOPIC_NAME))).thenReturn(List.of(topic));
        when(topic.getName()).thenReturn(TOPIC_NAME);
        when(topic.getPartitions()).thenReturn(List.of(partition));
        when(partition.getTopic()).thenReturn(TOPIC_NAME);
        when(partition.getId()).thenReturn(0);
        when(partition.getFirstOffset()).thenReturn(0L);
        when(partition.getLastOffset()).thenReturn(0L);

        RecordRepository repository = new RecordRepository();
        setField(repository, "kafkaModule", kafkaModule);
        setField(repository, "topicRepository", topicRepository);

        Map<String, org.akhq.models.Record> records = repository.getLastRecord(CLUSTER_ID, List.of(TOPIC_NAME));

        assertTrue(records.isEmpty());
        verify(consumer, never()).beginningOffsets(anyCollection());
        verify(consumer, never()).endOffsets(anyCollection());
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
