package org.akhq.modules;

import com.azure.core.credential.TokenCredential;
import com.azure.messaging.eventhubs.EventHubClientBuilder;
import com.azure.messaging.eventhubs.EventHubConsumerClient;
import com.azure.messaging.eventhubs.models.EventPosition;
import com.azure.messaging.eventhubs.models.PartitionEvent;
import com.azure.messaging.eventhubs.PartitionProperties;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.akhq.models.Partition;
import org.apache.kafka.common.TopicPartition;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Collectors;

@Singleton
public class AzureEventHubOffsetClient {
    private final KafkaModule kafkaModule;

    @Inject
    public AzureEventHubOffsetClient(KafkaModule kafkaModule) {
        this.kafkaModule = kafkaModule;
    }

    public Map<String, List<Partition.Offsets>> getOffsets(String clusterId, List<TopicPartition> partitions) {
        if (partitions.isEmpty()) {
            return Map.of();
        }

        String namespace = kafkaModule.getAzureFullyQualifiedNamespace(clusterId);
        TokenCredential credential = kafkaModule.getAzureSchemaRegistryCredential(clusterId);
        Map<String, List<TopicPartition>> partitionsByTopic = partitions.stream()
            .collect(Collectors.groupingBy(TopicPartition::topic, LinkedHashMap::new, Collectors.toList()));
        Map<String, List<Partition.Offsets>> offsetsByTopic = new HashMap<>();

        partitionsByTopic.forEach((topic, topicPartitions) -> {
            try (EventHubConsumerClient client = new EventHubClientBuilder()
                .credential(namespace, topic, credential)
                .consumerGroup(EventHubClientBuilder.DEFAULT_CONSUMER_GROUP_NAME)
                .buildConsumerClient()) {
                List<Partition.Offsets> offsets = new ArrayList<>(topicPartitions.size());
                for (TopicPartition partition : topicPartitions) {
                    PartitionProperties properties = client.getPartitionProperties(Integer.toString(partition.partition()));
                    offsets.add(toOffsets(partition.partition(), properties));
                }
                offsetsByTopic.put(topic, offsets);
            }
        });

        return offsetsByTopic;
    }

    public Map<TopicPartition, Long> getOffsetsAtOrAfterTimestamp(
        String clusterId,
        List<TopicPartition> partitions,
        long timestamp
    ) {
        if (partitions.isEmpty()) {
            return Map.of();
        }

        String namespace = kafkaModule.getAzureFullyQualifiedNamespace(clusterId);
        TokenCredential credential = kafkaModule.getAzureSchemaRegistryCredential(clusterId);
        Map<String, List<TopicPartition>> partitionsByTopic = partitions.stream()
            .collect(Collectors.groupingBy(TopicPartition::topic, LinkedHashMap::new, Collectors.toList()));
        Map<TopicPartition, Long> offsets = new HashMap<>();
        EventPosition position = EventPosition.fromEnqueuedTime(Instant.ofEpochMilli(timestamp));

        partitionsByTopic.forEach((topic, topicPartitions) -> {
            try (EventHubConsumerClient client = new EventHubClientBuilder()
                .credential(namespace, topic, credential)
                .consumerGroup(EventHubClientBuilder.DEFAULT_CONSUMER_GROUP_NAME)
                .buildConsumerClient()) {
                for (TopicPartition partition : topicPartitions) {
                    for (PartitionEvent event : client.receiveFromPartition(
                        Integer.toString(partition.partition()),
                        1,
                        position,
                        Duration.ofSeconds(2)
                    )) {
                        offsets.put(partition, event.getData().getSequenceNumber());
                        break;
                    }
                }
            }
        });

        return offsets;
    }

    static Partition.Offsets toOffsets(int partitionId, PartitionProperties properties) {
        if (properties.isEmpty()) {
            return new Partition.Offsets(partitionId, 0, 0);
        }

        return new Partition.Offsets(
            partitionId,
            properties.getBeginningSequenceNumber(),
            Math.addExact(properties.getLastEnqueuedSequenceNumber(), 1)
        );
    }
}
